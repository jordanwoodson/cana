package io.github.samolego.canta.ops

import android.os.Binder
import android.os.IBinder
import android.os.IInterface
import android.os.Parcel

/**
 * The Binder interface of Cana's Shizuku user service, written out by hand
 * because the Kotlin Multiplatform Android plugin can't compile AIDL. Both
 * ends always come from the same APK: Shizuku restarts the service when the
 * app's version changes.
 */
interface IShellService : IInterface {
    fun exec(argv: Array<String>, timeoutMs: Long): ShellResult
    fun destroy()

    abstract class Stub : Binder(), IShellService {
        init { attachInterface(this, DESCRIPTOR) }

        override fun asBinder(): IBinder = this

        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean = when (code) {
            INTERFACE_TRANSACTION -> { reply?.writeString(DESCRIPTOR); true }
            TRANSACTION_EXEC -> {
                data.enforceInterface(DESCRIPTOR)
                val result = exec(data.createStringArray() ?: emptyArray(), data.readLong())
                reply?.writeNoException()
                reply?.writeShellResult(result)
                true
            }
            TRANSACTION_DESTROY -> {
                data.enforceInterface(DESCRIPTOR)
                destroy()
                reply?.writeNoException()
                true
            }
            else -> super.onTransact(code, data, reply, flags)
        }

        private class Proxy(private val remote: IBinder) : IShellService {
            override fun asBinder(): IBinder = remote

            override fun exec(argv: Array<String>, timeoutMs: Long): ShellResult = transact(TRANSACTION_EXEC, {
                writeStringArray(argv)
                writeLong(timeoutMs)
            }) { ShellResult(readInt(), readString().orEmpty(), readString().orEmpty()) }

            override fun destroy() = transact(TRANSACTION_DESTROY, {}) {}

            private fun <T> transact(code: Int, write: Parcel.() -> Unit, read: Parcel.() -> T): T {
                val data = Parcel.obtain()
                val reply = Parcel.obtain()
                try {
                    data.writeInterfaceToken(DESCRIPTOR)
                    data.write()
                    remote.transact(code, data, reply, 0)
                    reply.readException()
                    return reply.read()
                } finally {
                    reply.recycle()
                    data.recycle()
                }
            }
        }

        companion object {
            const val DESCRIPTOR = "io.github.samolego.canta.ops.IShellService"
            private const val TRANSACTION_EXEC = FIRST_CALL_TRANSACTION + 1
            /** Shizuku stops a user service with this transaction code. */
            private const val TRANSACTION_DESTROY = FIRST_CALL_TRANSACTION + 16777114

            private fun Parcel.writeShellResult(result: ShellResult) {
                writeInt(result.exitCode)
                writeString(result.stdout)
                writeString(result.stderr)
            }

            fun asInterface(binder: IBinder?): IShellService? {
                if (binder == null) return null
                val local = binder.queryLocalInterface(DESCRIPTOR)
                return local as? IShellService ?: Proxy(binder)
            }
        }
    }
}
