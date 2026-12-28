package com.wa.beastclient.ui.screens

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Color
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material3.Text
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.domain.google.*
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTheme
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk=[35],application=Application::class)
class CajuzSocialScreenshotTest(private val dark:Boolean){
    @get:Rule val composeRule=createComposeRule()
    companion object {
        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name="dark={0}")
        fun modes():List<Array<Any>> = listOf(arrayOf<Any>(false),arrayOf<Any>(true))
    }
    private fun init(){
        RuntimeEnvironment.setQualifiers("pt-rBR-w411dp-h860dp-xxhdpi")
        com.wa.beastclient.core.i18n.AppStrings.init(RuntimeEnvironment.getApplication())
    }
    private fun captureChecked(name:String){
        val path="build/outputs/roborazzi/cajuz_social_${name}_${if(dark)"dark" else "light"}.png"
        composeRule.onRoot().captureRoboImage(path)
        if(dark){
            val bitmap=requireNotNull(BitmapFactory.decodeFile(path))
            val pixel=bitmap.getPixel(bitmap.width-3,bitmap.height-3)
            assertTrue("Dark $name must not have a light base surface",Color.red(pixel)+Color.green(pixel)+Color.blue(pixel)<360)
        }
    }
    private fun photo():Pair<SocialPostAttachment,File>{
        val f=File(RuntimeEnvironment.getApplication().cacheDir,"social_fixture.png")
        val bitmap=Bitmap.createBitmap(300,400,Bitmap.Config.ARGB_8888)
        val canvas=Canvas(bitmap);val paint=Paint()
        paint.color=Color.rgb(89,180,221);canvas.drawRect(0f,0f,300f,220f,paint)
        paint.color=Color.rgb(17,119,110);canvas.drawRect(0f,220f,300f,400f,paint)
        paint.color=Color.rgb(255,213,145);canvas.drawCircle(224f,80f,38f,paint)
        f.outputStream().use{bitmap.compress(Bitmap.CompressFormat.PNG,100,it)}
        val a=SocialPostAttachment("fixture_file","fixture_root","11111111-1111-4111-8111-111111111111",
            "Praia.png","image/png",f.length(),SocialDriveContract.checksum(f.readBytes()))
        return a to f
    }
    @Test fun profileGridIsThreeColumnsWithPortraitTiles(){
        init();val(a,file)=photo()
        val posts=listOf(SocialPostWire.newPost("Memórias","Viagem",emptyList(),listOf(a),3000),
            SocialPostWire.newPost("Roteiro","",emptyList(),emptyList(),2000),
            SocialPostWire.newPost("Pôr do sol","",emptyList(),listOf(a.copy(fileId="fixture2")),1000))
        var opened=""
        composeRule.setContent{
            WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,assetManager=LocalContext.current.assets){
                Box(Modifier.fillMaxSize().background(LocalWaColors.current.appSurface)){
                    SocialProfileContent(posts,SocialProfileData("Pessoa","Memórias e momentos.",a),{file},72.dp,true,
                        onOpen={opened=it.entityId},onNew={},onEdit={})
                }
            }
        }
        val bounds=posts.map{composeRule.onNodeWithTag("social-tile-${it.entityId}",useUnmergedTree=true).getBoundsInRoot()}
        for(b in bounds)assertTrue(kotlin.math.abs((b.right-b.left).value/(b.bottom-b.top).value-0.75f)<0.02f)
        assertEquals(bounds[0].top,bounds[1].top);assertEquals(bounds[1].top,bounds[2].top)
        assertTrue(bounds[0].left<bounds[1].left&&bounds[1].left<bounds[2].left)
        composeRule.onNodeWithText("Só você").assertExists()
        captureChecked("profile")
        composeRule.onNodeWithTag("social-tile-${posts[0].entityId}").performClick()
        assertEquals(posts[0].entityId,opened)
    }
    @Test fun mixedFeedPreservesChannelChronologyAndPrivatePostActions(){
        init();val(a,file)=photo()
        val now=System.currentTimeMillis()
        val personal=SocialPostWire.newPost("Um dia para guardar.","Viagem",listOf("praia"),listOf(a),now)
        val channel=ChatEntity("456@newsletter","Notícias")
        val item=FeedPost.Channel(MessageEntity("channel","456@newsletter","456@newsletter",timestamp=now-1_000,body="Notícia de teste"),channel)
        assertEquals(listOf("personal:${personal.entityId}",item.key),unifiedFeedRows(listOf(item),listOf(personal)).map{it.key})
        var edits=0;var channelOpens=0;var creates=0
        composeRule.setContent{
            WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,assetManager=LocalContext.current.assets){
                CajuzUpdatesFeed(posts=listOf(item),listState=rememberLazyListState(),bottomPadding=0.dp,
                    ready=true,failed=false,ownJid="me",hideAvatars=false,hideChannels=false,
                    onOpenChannel={channelOpens++},playbackAllowed=false,personalPosts=listOf(personal),onOpenSocial={},onCreateSocial={creates++},
                    personalCard={p,_,_,slot->CajuzSocialPostCard(p,SocialProfileData("Pessoa",""),{file},true,false,{}, {},{edits++},{},onMediaSlot=slot)})
            }
        }
        composeRule.onNodeWithTag("feed-social-create").performClick();assertEquals(1,creates)
        composeRule.onNodeWithTag("social-post-${personal.entityId}",useUnmergedTree=true).assertExists()
        composeRule.onNodeWithText("Só você").assertExists()
        captureChecked("feed")
        composeRule.onNodeWithTag("social-post-menu-${personal.entityId}").performClick()
        composeRule.onNodeWithText("Editar publicação").performClick()
        assertEquals(1,edits);assertEquals(0,channelOpens)
    }
    @Test fun hidingMediaClearsRetainedBitmapState(){
        init();val(a,file)=photo()
        val online=mutableStateOf(true)
        composeRule.setContent{
            CompositionLocalProvider(LocalSocialMediaOnline provides online.value){
                val loaded=rememberVerifiedSocialMedia(a,true){file}
                Text(if(loaded!=null)"media-visible" else "media-hidden")
            }
        }
        composeRule.onNodeWithText("media-visible").assertExists()
        composeRule.runOnIdle{online.value=false}
        composeRule.onNodeWithText("media-hidden").assertExists()
        composeRule.onNodeWithText("media-visible").assertDoesNotExist()
        composeRule.runOnIdle{online.value=true}
        composeRule.onNodeWithText("media-visible").assertExists()
    }
    @Test fun composerAllowsTextAndRealMediaControls(){
        init();val(a,file)=photo()
        val draft=SocialPostDraft(SocialPostWire.newPost("","",emptyList(),listOf(a),1000))
        var chosen="";var saved=""
        composeRule.setContent{
            WuppTheme(themeMode=if(dark)WuppThemeMode.AMOLED else WuppThemeMode.LIGHT,assetManager=LocalContext.current.assets){
                SocialPostEditorContent(draft,0.dp,false,false,{file},{},{saved=draft.caption},{chosen=it.single()})
            }
        }
        composeRule.onNodeWithTag("social-caption").performTextInput("Minha memória")
        composeRule.onNodeWithText("Fotos").performClick()
        assertEquals("image/*",chosen)
        composeRule.onNodeWithTag("social-publish").performClick()
        assertEquals("Minha memória",saved)
        captureChecked("editor")
    }
}
