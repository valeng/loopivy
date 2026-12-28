package io.github.valeng.loopivy

import android.content.Context
import androidx.core.content.edit
import io.github.valeng.loopivy.companion.PhoneMemory

private const val PHONE = "phone"
private const val KEY = "key"

/** Kept until another phone is linked or the app's data is cleared. */
class LinkedPhone(context: Context, private val vault: Vault = Vault()) : PhoneMemory {
    private val memory = context.getSharedPreferences("phone", Context.MODE_PRIVATE)

    override var phone: String?
        get() = memory.getString(PHONE, null)
        set(value) = memory.edit { putString(PHONE, value) }

    override var key: String?
        get() = memory.getString(KEY, null)?.let(vault::unlock)
        set(value) = memory.edit { putString(KEY, value?.let(vault::lock)) }
}
