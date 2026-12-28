package io.github.valeng.loopivy

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStoreException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LinkedPhoneTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val vault = Vault { testKey(1) }

    @Test
    fun `remembers the key of the phone, but not in a form that others can read`() {
        LinkedPhone(context, vault).key = "the key"

        assertEquals("the key", LinkedPhone(context, vault).key)
        assertNull("on another TV", LinkedPhone(context, Vault { testKey(2) }).key)
        val stored = context.getSharedPreferences("phone", 0).all
        assertFalse("$stored", "the key" in stored.toString())

        LinkedPhone(context, vault).key = null
        assertNull(LinkedPhone(context, vault).key)
    }

    @Test
    fun `a TV that cannot keep a secret forgets the key instead of the phone`() {
        LinkedPhone(context, vault).key = "of the phone before"
        val phone = LinkedPhone(context, Vault { throw KeyStoreException() })
        phone.phone = "someone"
        phone.key = "the key"

        assertNull(phone.key)
        assertNull("nothing old is left", LinkedPhone(context, vault).key)
        assertEquals("someone", phone.phone)
    }
}
