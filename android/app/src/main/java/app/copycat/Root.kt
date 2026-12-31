package app.copycat

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

object Root {
    class Result(val code: Int, val out: String)

    suspend fun run(cmd: String, timeoutSec: Long = 20): Result = withContext(Dispatchers.IO) {
        try {
            val p = ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start()
            if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                p.inputStream.close()
                Result(-1, Language.resources.getString(R.string.timed_out))
            } else {
                Result(p.exitValue(), p.inputStream.bufferedReader().use { it.readText().trim() })
            }
        } catch (e: Exception) {
            Result(-1, e.message ?: Language.resources.getString(R.string.su_failed))
        }
    }

    suspend fun available(): Boolean = run("id -u", 15).let { it.code == 0 && it.out.lines().lastOrNull() == "0" }
}
