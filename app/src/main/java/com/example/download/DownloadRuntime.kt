package com.example.download

import android.content.Context
import com.example.coach.ModelAssetManager
import com.example.update.AppUpdateManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** One process-wide owner shared by the foreground service and any Activity/ViewModel. */
class DownloadRuntime private constructor(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val models = ModelAssetManager(context.applicationContext, scope)
    val updates = AppUpdateManager(context.applicationContext, scope)

    companion object {
        @Volatile private var instance: DownloadRuntime? = null
        fun get(context: Context): DownloadRuntime = instance ?: synchronized(this) {
            instance ?: DownloadRuntime(context.applicationContext).also { instance = it }
        }
    }
}
