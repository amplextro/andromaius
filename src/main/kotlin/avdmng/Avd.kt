package avdmng

import java.io.File
import java.util.concurrent.TimeUnit

data class AvdStatus(val name: String, val serial: String?) {
    val isRunning: Boolean get() = serial != null
}

/**
 * Android SDK の emulator / adb コマンドの薄いラッパー。
 */
object Avd {
    private val sdkRoot: File by lazy {
        sequenceOf(
            System.getenv("ANDROID_HOME"),
            System.getenv("ANDROID_SDK_ROOT"),
            System.getenv("LOCALAPPDATA")?.plus("\\Android\\Sdk"),
        ).filterNotNull().map(::File).firstOrNull { it.isDirectory }
            ?: error("Android SDK が見つからない（ANDROID_HOME を設定してね）")
    }

    private val emulatorExe by lazy { File(sdkRoot, "emulator\\emulator.exe").path }
    private val adbExe by lazy { File(sdkRoot, "platform-tools\\adb.exe").path }

    fun status(): List<AvdStatus> {
        val running = runningAvds()
        return listAvds().map { AvdStatus(it, running[it]) }
    }

    fun start(name: String, coldBoot: Boolean = false) {
        val cmd = buildList {
            add(emulatorExe)
            add("-avd")
            add(name)
            if (coldBoot) add("-no-snapshot-load")
        }
        ProcessBuilder(cmd)
            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
    }

    fun stop(serial: String) {
        exec(adbExe, "-s", serial, "emu", "kill")
    }

    private fun listAvds(): List<String> =
        exec(emulatorExe, "-list-avds")
            .filterNot { it.startsWith("INFO") || it.startsWith("WARNING") }

    /** 起動中の AVD 名 -> adb シリアル */
    private fun runningAvds(): Map<String, String> =
        exec(adbExe, "devices")
            .filter { it.startsWith("emulator-") && it.endsWith("device") }
            .map { it.substringBefore('\t').trim() }
            .mapNotNull { serial -> avdNameOf(serial)?.let { it to serial } }
            .toMap()

    private fun avdNameOf(serial: String): String? =
        exec(adbExe, "-s", serial, "emu", "avd", "name").firstOrNull { it != "OK" }

    private fun exec(vararg cmd: String): List<String> {
        val proc = ProcessBuilder(*cmd)
            .redirectError(ProcessBuilder.Redirect.DISCARD)
            .start()
        val output = proc.inputStream.bufferedReader().readText()
        if (!proc.waitFor(15, TimeUnit.SECONDS)) proc.destroyForcibly()
        return output.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }
}
