package com.brokenpip3.fatto

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.brokenpip3.fatto.notification.DailyStore
import org.junit.Assert.assertEquals
import org.junit.Test

class DailyNotificationStoreTest {
    @Test fun historyIsBoundedAndIndependentOfDelivery() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("daily_test", Context.MODE_PRIVATE)
        prefs.edit().clear().putLong("target", 42).commit()
        val store = DailyStore(prefs)
        repeat(31) { store.record("Test $it") }
        val restored = DailyStore(prefs)
        assertEquals(30, restored.events.size)
        assertEquals("Test 30", restored.events.first())
        restored.clear()
        assertEquals(emptyList<String>(), store.events)
        assertEquals(42L, prefs.getLong("target", 0))
    }
}
