package com.aakash.novafork

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.os.Bundle
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.aakash.novafork.ui.AppLock
import com.aakash.novafork.ui.HomeSnapshot
import com.aakash.novafork.ui.MainActivity
import com.aakash.novafork.ui.common.OpeningPictures
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class NovaApp : Application(), ImageLoaderFactory {
    lateinit var graph: AppGraph
        private set

    override fun onCreate() {
        // First, so a crash anywhere below still leaves a report for the next start.
        CrashReporter.install(this)
        super.onCreate()
        StartTimes.onAppCreate()
        HomeSnapshot.readAhead(filesDir)
        com.aakash.novafork.player.MediaSource.loadPerVideoDecoding(this)
        graph = AppGraph(this)
        graph.appScope.launch(Dispatchers.IO) {
            // Not for a process Android starts for a scan or a widget: nobody is looking.
            val hero = if (opensScreen()) StartTimes.part("last home") { HomeSnapshot.peek()?.hero?.firstOrNull() } else null
            OpeningPictures.load(this@NovaApp, { graph.imageLoader }, hero, graph.settings.settings.value.heroStyle)
        }
        registerActivityLifecycleCallbacks(MainScreenLaunches())
        // Preferences › Appearance › Lock Nova Fork: covers every activity until the owner is confirmed.
        AppLock.install(this)
        // Preferences › Sources › Scan schedule: keeps the background scan in step with the setting.
        graph.appScope.launch {
            graph.awaitOpened()
            graph.settings.settings
                .map { it.scanEveryHours }
                .distinctUntilChanged()
                .collect { hours -> com.aakash.novafork.data.ScanSchedule.apply(this@NovaApp, hours) }
        }
    }

    /** Whether this process was started to show something, as opposed to working in the background. */
    private fun opensScreen(): Boolean {
        val state = ActivityManager.RunningAppProcessInfo()
        ActivityManager.getMyMemoryState(state)
        return state.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    /** Opening the main screen is an app launch for the library (see AppGraph.onMainScreenCreated). */
    private inner class MainScreenLaunches : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            if (activity is MainActivity) graph.onMainScreenCreated()
        }

        override fun onActivityStarted(activity: Activity) {
            graph.startedActivities.update { it + 1 }
        }

        override fun onActivityResumed(activity: Activity) = Unit

        override fun onActivityPaused(activity: Activity) = Unit

        override fun onActivityStopped(activity: Activity) {
            graph.startedActivities.update { it - 1 }
        }

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit

        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    /** Coil's singleton loader (OkHttp with secure DNS, video frames, smb:// art). */
    override fun newImageLoader(): ImageLoader = graph.imageLoader

    companion object {
        fun graph(context: Context): AppGraph = (context.applicationContext as NovaApp).graph
    }
}
