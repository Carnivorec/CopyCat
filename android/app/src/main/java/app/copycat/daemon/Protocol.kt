package app.copycat.daemon

import android.os.Parcel
import android.os.SharedMemory
import android.system.OsConstants

object Protocol {
    const val DESCRIPTOR = "app.copycat.IDaemon"
    const val CALLBACK_DESCRIPTOR = "app.copycat.IDaemonCallback"

    const val TX_REQUEST = android.os.IBinder.FIRST_CALL_TRANSACTION
    const val TX_SUBSCRIBE = android.os.IBinder.FIRST_CALL_TRANSACTION + 1
    const val TX_SEND_FILES = android.os.IBinder.FIRST_CALL_TRANSACTION + 2
    const val TX_OPEN_FILE = android.os.IBinder.FIRST_CALL_TRANSACTION + 3
    const val TX_EVENT = android.os.IBinder.FIRST_CALL_TRANSACTION

    fun writeJson(parcel: Parcel, json: String) {
        if (json.length <= 64 * 1024) {
            parcel.writeString(json)
            return
        }
        val bytes = json.toByteArray()
        SharedMemory.create("copycat", bytes.size).use { memory ->
            writeShared(memory, bytes)
            parcel.writeString(null)
            memory.writeToParcel(parcel, 0)
        }
    }

    fun readJson(parcel: Parcel): String {
        parcel.readString()?.let { return it }
        return SharedMemory.CREATOR.createFromParcel(parcel).use(::readShared)
    }

    internal fun writeShared(memory: SharedMemory, bytes: ByteArray) {
        val buffer = memory.mapReadWrite()
        try {
            buffer.put(bytes)
        } finally {
            SharedMemory.unmap(buffer)
        }
        check(memory.setProtect(OsConstants.PROT_READ))
    }

    internal fun readShared(memory: SharedMemory): String {
        val buffer = memory.mapReadOnly()
        return try {
            Charsets.UTF_8.decode(buffer).toString()
        } finally {
            SharedMemory.unmap(buffer)
        }
    }

    const val AUTHORITY = "app.copycat.daemon"
    const val METHOD_ATTACH = "attach"
    const val EXTRA_BINDER = "binder"
    const val METHOD_TRANSFER = "transfer"
    const val EXTRA_JSON = "json"
    const val METHOD_PROGRESS = "progress"
    const val EXTRA_OK = "ok"
    const val EXTRA_PROGRESS = "progress"
    const val METHOD_REMOVED = "removed"
    const val EXTRA_PATHS = "paths"

    const val CLIP_MARK = "app.copycat.origin"

    const val PACKAGE = "app.copycat"
    const val RECEIVE_ROOT = "/storage/emulated/0/Download/CopyCat"
    const val DATA_DIR = "/data/local/copycat"
    const val ROOT_DIR = "/data/adb/copycat"
}
