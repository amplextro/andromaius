package net.amplextro.andromaius

import java.io.File
import java.util.concurrent.TimeUnit

data class AvdStatus(val name: String, val serial: String?) {
    val isRunning: Boolean get() = serial != null
}

data class SystemImage(val pkg: String, val installed: Boolean) {
    /** "system-images;android-36;google_apis;x86_64" -> "android-36 / google_apis / x86_64" */
    val label: String
        get() = pkg.removePrefix("system-images;").replace(";", " / ")
}

data class DeviceInfo(
    val id: String,
    val name: String,
    val oem: String,
    val diagonalInches: Double? = null,
    val widthPx: Int? = null,
    val heightPx: Int? = null,
    val density: String? = null,
) {
    /** 例: 6.4" · 1080×2400 · 420dpi */
    val spec: String
        get() = listOfNotNull(
            diagonalInches?.let { "$it\"" },
            if (widthPx != null && heightPx != null) "${widthPx}×${heightPx}" else null,
            density,
        ).joinToString(" · ")
}

/**
 * Android SDK の emulator / adb / sdkmanager / avdmanager の薄いラッパー。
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
    private val sdkmanagerBat by lazy { File(sdkRoot, "cmdline-tools\\latest\\bin\\sdkmanager.bat") }
    private val avdmanagerBat by lazy { File(sdkRoot, "cmdline-tools\\latest\\bin\\avdmanager.bat") }

    /** AVD 定義 (.ini / .avd) の置き場所 */
    private val avdHome: File by lazy {
        System.getenv("ANDROID_AVD_HOME")?.let(::File)
            ?: File(System.getProperty("user.home"), ".android\\avd")
    }

    val hasCmdlineTools: Boolean
        get() = sdkmanagerBat.isFile && avdmanagerBat.isFile

    // ---- 一覧・状態 ----

    fun status(): List<AvdStatus> {
        val running = runningAvds()
        return listAvds().map { AvdStatus(it, running[it]) }
    }

    private fun listAvds(): List<String> =
        exec(listOf(emulatorExe, "-list-avds"))
            .filterNot { it.startsWith("INFO") || it.startsWith("WARNING") }

    /** 起動中の AVD 名 -> adb シリアル */
    private fun runningAvds(): Map<String, String> =
        exec(listOf(adbExe, "devices"))
            .filter { it.startsWith("emulator-") && it.endsWith("device") }
            .map { it.substringBefore('\t').trim() }
            .mapNotNull { serial -> avdNameOf(serial)?.let { it to serial } }
            .toMap()

    private fun avdNameOf(serial: String): String? =
        exec(listOf(adbExe, "-s", serial, "emu", "avd", "name")).firstOrNull { it != "OK" }

    // ---- 起動・停止 ----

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
        exec(listOf(adbExe, "-s", serial, "emu", "kill"))
    }

    // ---- ワイプ・削除 ----

    /** ユーザーデータ・キャッシュ・スナップショットを消す（AVD 定義は残す） */
    fun wipe(name: String) {
        val dir = avdDir(name) ?: error("AVD のデータディレクトリが見つからない: $name")
        File(dir, "snapshots").deleteRecursively()
        listOf("userdata-qemu.img", "userdata-qemu.img.qcow2", "cache.img", "cache.img.qcow2")
            .forEach { File(dir, it).delete() }
    }

    fun delete(name: String) {
        if (hasCmdlineTools) {
            execTools(listOf(avdmanagerBat.path, "delete", "avd", "-n", name), mergeStderr = true)
        } else {
            // avdmanager が無い場合は手動で削除（実体は .ini とデータディレクトリだけ）
            avdDir(name)?.deleteRecursively()
            File(avdHome, "$name.ini").delete()
        }
        if (File(avdHome, "$name.ini").isFile) error("削除に失敗した: $name")
    }

    // ---- config.ini ----

    fun readConfig(name: String): List<Pair<String, String>> {
        val file = configFile(name)
        if (!file.isFile) error("config.ini が見つからない: $name")
        return file.readLines().mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx <= 0) null
            else line.substring(0, idx).trim() to line.substring(idx + 1).trim()
        }
    }

    fun writeConfig(name: String, entries: List<Pair<String, String>>) {
        configFile(name).writeText(
            entries.joinToString("\n") { (k, v) -> "$k=$v" } + "\n"
        )
    }

    private fun configFile(name: String): File =
        File(avdDir(name) ?: error("AVD のデータディレクトリが見つからない: $name"), "config.ini")

    fun openConfigInEditor(name: String) {
        val file = configFile(name)
        try {
            java.awt.Desktop.getDesktop().open(file)
        } catch (e: Exception) {
            // .ini の関連付けが無い環境向けフォールバック
            ProcessBuilder("notepad.exe", file.absolutePath).start()
        }
    }

    fun revealConfigInExplorer(name: String) {
        ProcessBuilder("explorer.exe", "/select,${configFile(name).absolutePath}").start()
    }

    private fun avdDir(name: String): File? =
        File(avdHome, "$name.ini").takeIf { it.isFile }
            ?.readLines()
            ?.firstOrNull { it.startsWith("path=") }
            ?.removePrefix("path=")?.trim()
            ?.let(::File)?.takeIf { it.isDirectory }

    // ---- 作成（cmdline-tools が必要） ----

    fun listDevices(): List<DeviceInfo> {
        val ids = execTools(listOf(avdmanagerBat.path, "list", "device", "-c"))
            .filterNot { it.contains(':') || it.startsWith("Warning") || it.startsWith("Error") }
        return ids.map { id -> deviceDefinitions[id] ?: DeviceInfo(id = id, name = id, oem = "") }
            .sortedBy { it.name.lowercase() }
    }

    /**
     * デバイス定義（画面サイズ・density）。avdmanager にはこの情報を出すオプションが無いので、
     * cmdline-tools の sdklib.core.jar に同梱されている devices.xml 等を直接パースする。
     */
    private val deviceDefinitions: Map<String, DeviceInfo> by lazy {
        val result = mutableMapOf<String, DeviceInfo>()
        val jar = File(sdkRoot, "cmdline-tools\\latest\\lib\\sdklib\\sdklib.core.jar")
        if (jar.isFile) {
            java.util.zip.ZipFile(jar).use { zip ->
                zip.entries().asSequence()
                    .filter { it.name.startsWith("com/android/sdklib/devices/") && it.name.endsWith(".xml") }
                    .toList()
                    .forEach { entry ->
                        runCatching { parseDeviceXml(zip.getInputStream(entry)) }
                            .getOrDefault(emptyList())
                            .forEach { result[it.id] = it }
                    }
            }
        }
        // ユーザー定義デバイス（Android Studio で作ったカスタムプロファイル）
        val userXml = File(System.getProperty("user.home"), ".android\\devices.xml")
        if (userXml.isFile) {
            runCatching { userXml.inputStream().use(::parseDeviceXml) }
                .getOrDefault(emptyList())
                .forEach { result[it.id] = it }
        }
        result
    }

    private fun parseDeviceXml(input: java.io.InputStream): List<DeviceInfo> {
        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance()
            .apply { isNamespaceAware = true }
            .newDocumentBuilder()
            .parse(input)
        val nodes = doc.getElementsByTagNameNS("*", "device")
        return (0 until nodes.length).mapNotNull { i ->
            val el = nodes.item(i) as? org.w3c.dom.Element ?: return@mapNotNull null
            fun text(local: String): String? =
                el.getElementsByTagNameNS("*", local).item(0)
                    ?.textContent?.trim()?.takeIf { it.isNotEmpty() }

            val name = text("name") ?: return@mapNotNull null
            DeviceInfo(
                id = text("id") ?: name,
                name = name,
                oem = text("manufacturer") ?: "",
                diagonalInches = text("diagonal-length")?.toDoubleOrNull(),
                widthPx = text("x-dimension")?.toIntOrNull(),
                heightPx = text("y-dimension")?.toIntOrNull(),
                density = text("pixel-density"),
            )
        }
    }

    fun listSystemImages(): List<SystemImage> {
        val lines = execTools(listOf(sdkmanagerBat.path, "--list"), timeoutSec = 180)
        val installed = mutableSetOf<String>()
        val all = mutableSetOf<String>()
        var inInstalled = false
        for (line in lines) {
            val lower = line.lowercase()
            when {
                lower.startsWith("installed packages") -> inInstalled = true
                lower.startsWith("available packages") -> inInstalled = false
            }
            val pkg = line.substringBefore('|').trim()
            if (pkg.startsWith("system-images;") && pkg.endsWith(";x86_64")) {
                all += pkg
                if (inInstalled) installed += pkg
            }
        }
        return all.map { SystemImage(it, it in installed) }
            .sortedWith(compareByDescending<SystemImage> { apiLevel(it.pkg) }.thenBy { it.pkg })
    }

    private fun apiLevel(pkg: String): Int =
        Regex("android-(\\d+)").find(pkg)?.groupValues?.get(1)?.toIntOrNull() ?: -1

    fun installSystemImage(pkg: String) {
        // ライセンス確認プロンプトには y を流し込む
        val out = execTools(
            listOf(sdkmanagerBat.path, pkg),
            stdin = "y\n".repeat(10),
            timeoutSec = 3600,
            mergeStderr = true,
        )
        val installedDir = File(sdkRoot, pkg.replace(';', '\\'))
        if (!installedDir.isDirectory) {
            error("システムイメージのインストールに失敗:\n" + out.takeLast(5).joinToString("\n"))
        }
    }

    fun create(name: String, device: String, imagePkg: String) {
        // 「カスタムハードウェアプロファイルを作る？」には no を返す
        val out = execTools(
            listOf(avdmanagerBat.path, "create", "avd", "-n", name, "-k", imagePkg, "-d", device),
            stdin = "no\n",
            timeoutSec = 120,
            mergeStderr = true,
        )
        if (!File(avdHome, "$name.ini").isFile) {
            error("AVD の作成に失敗:\n" + out.takeLast(5).joinToString("\n"))
        }
        enableHardwareKeyboard(name)
    }

    /**
     * avdmanager のデフォルトは hw.keyboard=no でホストのキーボードが効かない。
     * Android Studio が作る AVD に合わせて yes にする。
     */
    private fun enableHardwareKeyboard(name: String) {
        runCatching {
            val config = readConfig(name)
            val updated =
                if (config.any { it.first == "hw.keyboard" }) {
                    config.map { if (it.first == "hw.keyboard") "hw.keyboard" to "yes" else it }
                } else {
                    config + ("hw.keyboard" to "yes")
                }
            writeConfig(name, updated)
        }
    }

    // ---- プロセス実行 ----

    private fun exec(
        cmd: List<String>,
        stdin: String? = null,
        timeoutSec: Long = 15,
        mergeStderr: Boolean = false,
    ): List<String> {
        val pb = ProcessBuilder(cmd)
        if (mergeStderr) pb.redirectErrorStream(true)
        else pb.redirectError(ProcessBuilder.Redirect.DISCARD)
        val proc = pb.start()
        if (stdin != null) {
            proc.outputStream.bufferedWriter().use { it.write(stdin) }
        } else {
            proc.outputStream.close()
        }
        val output = proc.inputStream.bufferedReader().readText()
        if (!proc.waitFor(timeoutSec, TimeUnit.SECONDS)) proc.destroyForcibly()
        return output.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }

    /** .bat ツール（sdkmanager / avdmanager）用。cmd /c 経由 + JAVA_HOME を通す */
    private fun execTools(
        cmd: List<String>,
        stdin: String? = null,
        timeoutSec: Long = 60,
        mergeStderr: Boolean = false,
    ): List<String> {
        if (!hasCmdlineTools) error("cmdline-tools が未インストールだよ")
        val pb = ProcessBuilder(listOf("cmd", "/c") + cmd)
        pb.environment()["JAVA_HOME"] = System.getProperty("java.home")
        if (mergeStderr) pb.redirectErrorStream(true)
        else pb.redirectError(ProcessBuilder.Redirect.DISCARD)
        val proc = pb.start()
        if (stdin != null) {
            proc.outputStream.bufferedWriter().use { it.write(stdin) }
        } else {
            proc.outputStream.close()
        }
        val output = proc.inputStream.bufferedReader().readText()
        if (!proc.waitFor(timeoutSec, TimeUnit.SECONDS)) proc.destroyForcibly()
        return output.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }
}
