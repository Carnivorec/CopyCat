package app.copycat.daemon

import android.os.Parcel
import android.os.SharedMemory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProtocolTest {
    @Test fun largeJsonStaysOutsideBinderBuffer() {
        val parcel = Parcel.obtain()
        try {
            val large = """{"data":"${"测试🐾".repeat(150_000)}"}"""
            Protocol.writeJson(parcel, "{}")
            Protocol.writeJson(parcel, large)
            assertTrue(parcel.dataSize() < 1024)
            parcel.setDataPosition(0)
            assertEquals("{}", Protocol.readJson(parcel))
            assertEquals(null, parcel.readString())
            val bytes = large.toByteArray()
            SharedMemory.create("test", bytes.size).use { memory ->
                Protocol.writeShared(memory, bytes)
                assertTrue(large == Protocol.readShared(memory))
            }
        } finally {
            parcel.recycle()
        }
    }
}
