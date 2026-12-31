package io.github.wotevu.bookcradle.core

import com.russhwolf.settings.Settings
import com.russhwolf.settings.set

/** Locks a secret for keeping, in the safest way a system offers. */
interface Vault {
    fun lock(secret: String): String

    /** Null if it cannot be read, for example after a restore on another device. */
    fun open(locked: String): String?
}

/** Stores the sign-in; its tokens go through the [Vault]. The password is not stored. */
object Keep {
    private lateinit var store: Settings
    private lateinit var vault: Vault

    /** Tests have no vault. */
    var plain = false

    fun open(kept: Settings, lock: Vault) {
        store = kept
        vault = lock
    }

    var server: String
        get() = store.getString("server", "")
        set(v) = store.set("server", v)

    var user: String
        get() = store.getString("user", "")
        set(v) = store.set("user", v)

    var access: String
        get() = read("access")
        set(v) = write("access", v)

    var refresh: String
        get() = read("refresh")
        set(v) = write("refresh", v)

    val signedIn
        get() = server.isNotEmpty() && refresh.isNotEmpty()

    /**
     * Like [signedIn] without unlocking, so it is fast: whether a sign-in is stored, readable or
     * not. For lists and images.
     */
    val known
        get() = store.getString("refresh", "").isNotEmpty()

    fun forget() {
        store.remove("access")
        store.remove("refresh")
    }

    private fun write(name: String, v: String) =
        store.set(name, if (plain || v.isEmpty()) v else vault.lock(v))

    private fun read(name: String): String {
        val kept = store.getString(name, "")
        return if (plain || kept.isEmpty()) kept else vault.open(kept) ?: ""
    }
}
