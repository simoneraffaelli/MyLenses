package sr.app.mylenses.utils.data.store

import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

internal fun storeAppCheckProvider() = DebugAppCheckProviderFactory.getInstance()
