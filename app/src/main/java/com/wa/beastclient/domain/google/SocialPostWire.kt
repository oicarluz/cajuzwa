package com.wa.beastclient.domain.google

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Wire shared with the Web. No WhatsApp identity or public audience fields. */
internal object SocialPostWire {
    const val VERSION = 1
    const val MAX_ATTACHMENTS = 10
    const val MAX_CAPTION = 10_000
    const val MAX_TAGS = 12
    const val PROFILE = "profile"
    val sha = Regex("^[a-f0-9]{64}$")
    fun newId() = UUID.randomUUID().toString()
    fun uuid(s: String) = SocialDriveContract.isCircleId(s)
    fun text(s: String, max: Int) = s.length <= max && s.none { it == '\u0000' }
    fun attachment(a: SocialPostAttachment) =
        SocialDriveContract.isId(a.fileId) && SocialDriveContract.isId(a.rootId) && uuid(a.circleId) &&
        SocialDriveContract.validName(a.name) && SocialDriveContract.validMime(a.mime) &&
        a.size in 1..SocialDriveContract.MAX_UPLOAD.toLong() && sha.matches(a.sha256)
    fun validate(op: SocialRevision): SocialRevision {
        require(uuid(op.id) && (op.kind == "post" && uuid(op.entityId) || op.kind == "profile" && op.entityId == PROFILE))
        require(op.createdAt > 0 && op.modifiedAt in op.createdAt..9_007_199_254_740_991L && (op.kind!="profile" || op.createdAt==1L) && op.parents.size <= 64 &&
            op.parents.distinct().size == op.parents.size && op.id !in op.parents && op.parents.all(::uuid))
        if(op.deleted) {
            require(op.kind=="post" && op.parents.isNotEmpty() && op.post==null && op.profile==null)
        } else when(op.kind){
            "post" -> {
                val d=requireNotNull(op.post);require(op.profile==null)
                require(text(d.caption,MAX_CAPTION) && text(d.album,120) && d.tags.size<=MAX_TAGS &&
                    d.tags.all{it.isNotBlank() && text(it,64)} && d.tags.distinct().size==d.tags.size &&
                    d.attachments.size<=MAX_ATTACHMENTS && d.attachments.all(::attachment) &&
                    d.attachments.map{it.rootId to it.fileId}.distinct().size==d.attachments.size &&
                    (d.caption.isNotBlank() || d.attachments.isNotEmpty()))
            }
            "profile" -> {
                val d=requireNotNull(op.profile);require(op.post==null)
                require(d.name.isNotBlank() && text(d.name,100) && text(d.bio,300) &&
                    (d.avatar==null || attachment(d.avatar) && d.avatar.mime.startsWith("image/")))
            }
            else -> error("Social kind")
        }
        return op
    }
    private fun only(o:JSONObject, allowed:Set<String>) { require(o.keys().asSequence().all{it in allowed}) }
    private fun strings(a:JSONArray):List<String> = (0 until a.length()).map{a.getString(it)}
    private fun getAttachment(o:JSONObject):SocialPostAttachment {
        only(o,setOf("fileId","rootId","circleId","name","mime","size","sha256"))
        return SocialPostAttachment(o.getString("fileId"),o.getString("rootId"),o.getString("circleId"),
            o.getString("name"),o.getString("mime"),o.getLong("size"),o.getString("sha256"))
    }
    fun read(o:JSONObject):SocialRevision {
        only(o,setOf("schema","id","entityId","kind","parents","createdAt","modifiedAt","deleted","post","profile"))
        require(o.getInt("schema")==VERSION)
        val post=o.optJSONObject("post")?.let{d->
            only(d,setOf("caption","album","tags","attachments"))
            val a=d.getJSONArray("attachments")
            SocialPostData(d.getString("caption"),d.getString("album"),strings(d.getJSONArray("tags")),
                (0 until a.length()).map{getAttachment(a.getJSONObject(it))})
        }
        val profile=o.optJSONObject("profile")?.let{d->
            only(d,setOf("name","bio","avatar"))
            SocialProfileData(d.getString("name"),d.getString("bio"),d.optJSONObject("avatar")?.let(::getAttachment))
        }
        return validate(SocialRevision(o.getString("id"),o.getString("entityId"),o.getString("kind"),
            strings(o.getJSONArray("parents")),o.getLong("createdAt"),o.getLong("modifiedAt"),
            o.getBoolean("deleted"),post,profile))
    }
    private fun json(a:SocialPostAttachment)=JSONObject().put("fileId",a.fileId).put("rootId",a.rootId)
        .put("circleId",a.circleId).put("name",a.name).put("mime",a.mime).put("size",a.size).put("sha256",a.sha256)
    fun json(op:SocialRevision):JSONObject {
        validate(op)
        return JSONObject().put("schema",VERSION).put("id",op.id).put("entityId",op.entityId).put("kind",op.kind)
            .put("parents",JSONArray(op.parents)).put("createdAt",op.createdAt).put("modifiedAt",op.modifiedAt).put("deleted",op.deleted)
            .apply{
                op.post?.let{d->put("post",JSONObject().put("caption",d.caption).put("album",d.album)
                    .put("tags",JSONArray(d.tags)).put("attachments",JSONArray(d.attachments.map(::json))))}
                op.profile?.let{d->put("profile",JSONObject().put("name",d.name).put("bio",d.bio).apply{
                    d.avatar?.let{put("avatar",json(it))}
                })}
            }
    }
    /** Read all roots; do not use timestamp to resolve concurrent edits. Reject incomplete graph. */
    fun heads(ops:List<SocialRevision>):List<List<SocialRevision>> {
        require(ops.size<=10_000)
        val byId=linkedMapOf<String,SocialRevision>()
        for(op in ops){validate(op);val old=byId.putIfAbsent(op.id,op);require(old==null || old==op)}
        val unique=byId.values.toList()
        val groups=unique.groupBy{it.kind to it.entityId}
        return groups.values.map{group->
            require(group.map{it.createdAt}.distinct().size==1)
            val ids=group.associateBy{it.id}
            require(group.count{it.parents.isEmpty()}>=1)
            group.forEach{op->op.parents.forEach{p->require(ids.containsKey(p))}}
            val counts=group.associate { it.id to it.parents.size }.toMutableMap()
            val children=mutableMapOf<String,MutableList<String>>()
            for(op in group)for(parent in op.parents)children.getOrPut(parent){mutableListOf()}.add(op.id)
            val queue=java.util.ArrayDeque<String>()
            counts.filterValues{it==0}.keys.forEach{queue.add(it)}
            var visited=0
            while(queue.isNotEmpty()){
                val id=queue.removeFirst();visited++
                for(child in children[id].orEmpty()){
                    val n=counts.getValue(child)-1;counts[child]=n
                    if(n==0)queue.add(child)
                }
            }
            require(visited==group.size){"Social revision cycle"}
            val covered=group.flatMap{it.parents}.toSet()
            group.filter{it.id !in covered}.sortedBy{it.id}.also{require(it.isNotEmpty())}
        }
    }
    fun activePosts(ops:List<SocialRevision>)=heads(ops).mapNotNull{it.singleOrNull()}
        .filter{it.kind=="post" && !it.deleted}.sortedWith(compareByDescending<SocialRevision>{it.createdAt}.thenBy{it.entityId})
    fun newPost(caption:String,album:String,tags:List<String>,attachments:List<SocialPostAttachment>,now:Long)=
        validate(SocialRevision(newId(),newId(),"post",emptyList(),now,now,false,SocialPostData(caption,album,tags,attachments)))
    fun editPost(prior:SocialRevision,data:SocialPostData,now:Long):SocialRevision {
        require(prior.kind=="post" && !prior.deleted)
        return validate(prior.copy(id=newId(),parents=listOf(prior.id),modifiedAt=maxOf(prior.modifiedAt,now),post=data))
    }
    fun deletePost(prior:SocialRevision,now:Long):SocialRevision {
        require(prior.kind=="post" && !prior.deleted)
        return validate(prior.copy(id=newId(),parents=listOf(prior.id),modifiedAt=maxOf(prior.modifiedAt,now),deleted=true,post=null))
    }
    fun profile(prior:SocialRevision?,data:SocialProfileData,now:Long):SocialRevision {
        require(prior==null || prior.kind=="profile" && prior.entityId==PROFILE)
        return validate(SocialRevision(newId(),PROFILE,"profile",prior?.let{listOf(it.id)}.orEmpty(),1L,
            maxOf(prior?.modifiedAt?:1L,now),false,profile=data))
    }
}

internal data class SocialPostAttachment(val fileId:String,val rootId:String,val circleId:String,val name:String,
                                         val mime:String,val size:Long,val sha256:String)
internal data class SocialPostData(val caption:String,val album:String="",val tags:List<String> = emptyList(),
                                   val attachments:List<SocialPostAttachment> = emptyList())
internal data class SocialProfileData(val name:String,val bio:String="",val avatar:SocialPostAttachment?=null)
internal data class SocialRevision(val id:String,val entityId:String,val kind:String,val parents:List<String>,val createdAt:Long,
                                   val modifiedAt:Long,val deleted:Boolean,val post:SocialPostData?=null,val profile:SocialProfileData?=null)
