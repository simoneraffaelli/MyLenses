package sr.app.mylenses.utils.data.store

import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory

internal fun storeAppCheckProvider() = PlayIntegrityAppCheckProviderFactory.getInstance()
