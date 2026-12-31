package io.github.wotevu.bookcradle.core

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * Keeps what was used last, up to [most] in total. [size] says how much one value counts; without
 * it every value counts one.
 */
class Lru<K : Any, V : Any>(private val most: Int, private val size: (V) -> Int = { 1 }) {
    private val lock = SynchronizedObject()
    /** The one used last is at the end. */
    private val kept = LinkedHashMap<K, V>()
    private var total = 0

    fun get(key: K): V? =
        synchronized(lock) {
            val v = kept.remove(key)
            if (v != null) kept[key] = v
            v
        }

    fun put(key: K, value: V) =
        synchronized(lock) {
            kept.remove(key)?.let { total -= size(it) }
            kept[key] = value
            total += size(value)
            while (total > most && kept.isNotEmpty()) {
                val oldest = kept.keys.first()
                kept.remove(oldest)?.let { total -= size(it) }
            }
        }

    fun clear() =
        synchronized(lock) {
            kept.clear()
            total = 0
        }
}
