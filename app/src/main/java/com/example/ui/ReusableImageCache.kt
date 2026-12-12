package com.example.ui

import java.lang.ref.WeakReference

/**
 * Keep one image warm, but remember live evicted images weakly. Compose may still draw an
 * evicted image; reusing it avoids a second decode without retaining it after the last draw.
 * All operations, including loading, are serialized to avoid duplicate concurrent decodes.
 */
internal class ReusableImageCache<K : Any, V : Any> {
    private val live = mutableMapOf<K, WeakReference<V>>()
    private var strongValue: V? = null

    @Synchronized
    fun getOrLoad(key: K, load: () -> V?): V? {
        val value = live[key]?.get() ?: load() ?: return null
        live.entries.removeAll { it.value.get() == null }
        live[key] = WeakReference(value)
        strongValue = value
        return value
    }

    @Synchronized
    fun evictStrongReferences() {
        strongValue = null
        live.entries.removeAll { it.value.get() == null }
    }
}
