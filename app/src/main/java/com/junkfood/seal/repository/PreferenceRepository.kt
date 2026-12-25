package com.junkfood.seal.repository

import com.junkfood.seal.util.booleanDefault
import com.junkfood.seal.util.getStringDefault
import com.junkfood.seal.util.intDefault
import com.junkfood.seal.util.longDefault
import com.tencent.mmkv.MMKV

internal interface StringPreferences {
    fun readString(key: String): String?

    fun put(key: String, value: String): Boolean
}

internal interface PreferenceRepository : StringPreferences {
    fun getInt(key: String, default: Int = key.intDefault()): Int

    fun getBoolean(key: String, default: Boolean = key.booleanDefault()): Boolean

    fun getLong(key: String, default: Long = key.longDefault()): Long

    fun getString(key: String, default: String = key.getStringDefault()) = readString(key) ?: default

    fun getStringSet(key: String): Set<String>

    fun containsKey(key: String): Boolean

    fun put(key: String, value: Int): Boolean

    fun put(key: String, value: Boolean): Boolean

    fun put(key: String, value: Long): Boolean

    fun put(key: String, value: Set<String>): Boolean
}

internal class MmkvPreferenceRepository(private val store: MMKV) : PreferenceRepository {
    override fun getInt(key: String, default: Int) = store.decodeInt(key, default)

    override fun getBoolean(key: String, default: Boolean) = store.decodeBool(key, default)

    override fun getLong(key: String, default: Long) = store.decodeLong(key, default)

    override fun readString(key: String) = store.decodeString(key)

    override fun getStringSet(key: String): Set<String> = store.decodeStringSet(key) ?: emptySet()

    override fun containsKey(key: String) = store.containsKey(key)

    override fun put(key: String, value: String) = store.encode(key, value)

    override fun put(key: String, value: Int) = store.encode(key, value)

    override fun put(key: String, value: Boolean) = store.encode(key, value)

    override fun put(key: String, value: Long) = store.encode(key, value)

    override fun put(key: String, value: Set<String>) = store.encode(key, value)
}
