package sr.app.mylenses.utils.data.store

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow

// Only synthetic data can be reached in this variant.
internal fun createStoreAccess(@Suppress("UNUSED_PARAMETER") scope: CoroutineScope): StoreAccess =
    object : StoreAccess {
        override val enabled = MutableStateFlow(true)
        override fun refresh() = Unit
    }
