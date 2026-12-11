package com.wa.beastclient.domain.lists

import android.content.Context
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.bridge.whatsbridge.Whatsbridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Serialize native reads from the editor and periodic refresh. Only explicit user refresh
 * may rebuild an uninitialized baseline. Automatic refresh reads the committed local projection. */
internal object RemoteLabelReader {
    private val lock = Mutex()
    suspend fun read(context: Context, accountId: String, generation: Long, rebuild: Boolean): RemoteLabelSnapshot =
        lock.withLock {
            if (AccountManager.activeAccountId.value != accountId || AccountManager.accountGeneration.value != generation)
                return@withLock RemoteLabelSnapshot(RemoteLabelState.ERROR)
            val result = withContext(Dispatchers.IO) {
                val dir = AccountManager.dataDir(context, accountId).absolutePath
                decodeRemoteLabels(runCatching { Whatsbridge.getChatLabelsJson(dir, rebuild) }.getOrDefault(""))
            }
            if (AccountManager.activeAccountId.value == accountId && AccountManager.accountGeneration.value == generation)
                result
            else RemoteLabelSnapshot(RemoteLabelState.ERROR)
        }
}
