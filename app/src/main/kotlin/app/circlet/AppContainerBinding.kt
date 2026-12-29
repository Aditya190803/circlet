package app.circlet

import android.content.Context
import app.circlet.core.SystemTimeSource
import app.circlet.core.fake.FakeCirclet
import app.circlet.core.fake.FakeScenario

private object Bound {
    @Volatile
    var instance: AppContainer? = null

    @Volatile
    var demo: FakeScenario = FakeScenario.PAIRED
}

/** The demo the fakes start in. Read by [bind] when the process is on the fake backend. */
var AppContainer.Companion.demo: FakeScenario
    get() = Bound.demo
    set(value) {
        Bound.demo = value
    }

/** Blocks until storage is open. Call it on Dispatchers.IO: the opening itself needs a free Dispatchers.Default thread, and a two-core phone has only two. */
fun AppContainer.Companion.get(context: Context): AppContainer =
    Bound.instance ?: synchronized(Bound) { Bound.instance ?: bind(context.applicationContext).also { Bound.instance = it } }

/**
 * Real storage and the strap, unless this is a core-only build or the debug
 * switch `circlet_debug` / `prefer_fake` is set. That switch defaults to off.
 */
private fun bind(context: Context): AppContainer {
    if (BuildConfig.DEBUG && (!AppBootstrap.bindsInApplication || BackendSwitch.preferFake(context))) {
        return AppContainer.of(FakeCirclet(SystemTimeSource, Bound.demo), SystemTimeSource)
    }
    return AppBootstrap.openReal(context)
}
