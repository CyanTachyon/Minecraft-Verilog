package moe.tachyon.yosys

import kotlinx.serialization.json.*
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI

/**
 * Yosys 运行时管理器
 *
 * 自动检测当前系统平台, 从 GitHub 下载 OSS CAD Suite 二进制包,
 * 解压并缓存, 返回 yosys 可执行文件路径.
 *
 * @param cacheDir 缓存目录, 用于存放下载的 yosys 二进制文件
 */
class YosysManager(
    private val cacheDir: File = File(System.getProperty("user.home"), ".verilog-yosys")
)
{

    companion object
    {
        private const val GITHUB_API =
            "https://api.github.com/repos/YosysHQ/oss-cad-suite-build/releases/latest"

        /** 下载缓冲区大小 */
        private const val BUFFER_SIZE = 8192

        /** HTTP 请求超时 (毫秒) */
        private const val CONNECT_TIMEOUT = 15_000
        private const val READ_TIMEOUT = 30_000
    }

    // ─────────────────── 平台定义 ───────────────────

    enum class OsPlatform(val assetPrefix: String)
    {
        LINUX("linux"),
        DARWIN("darwin"),
        WINDOWS("windows")
    }

    enum class CpuArch(val assetSuffix: String)
    {
        X64("x64"),
        ARM64("arm64")
    }

    data class Platform(val os: OsPlatform, val arch: CpuArch)
    {
        /** OSS CAD Suite 资源名中的平台标识, 例如 "linux-x64" */
        val assetTag: String get() = "${os.assetPrefix}-${arch.assetSuffix}"

        /** 压缩包扩展名 */
        val archiveExtension: String get() = if (os == OsPlatform.WINDOWS) "exe" else "tgz"

        /** yosys 可执行文件相对路径 */
        val yosysBinaryRelPath: String
            get() = if (os == OsPlatform.WINDOWS)
            {
                "oss-cad-suite/bin/yosys.exe"
            }
            else
            {
                "oss-cad-suite/bin/yosys"
            }
    }

    // ─────────────────── 公开 API ───────────────────

    /**
     * 检测当前系统平台
     * @throws UnsupportedOperationException 不支持的平台
     */
    fun detectPlatform(): Platform
    {
        val osName = System.getProperty("os.name").lowercase()
        val archName = System.getProperty("os.arch").lowercase()

        val os = when
        {
            "linux" in osName                     -> OsPlatform.LINUX
            "mac" in osName || "darwin" in osName -> OsPlatform.DARWIN
            "win" in osName                       -> OsPlatform.WINDOWS
            else                                  -> throw UnsupportedOperationException("不支持的操作系统: $osName")
        }

        val arch = when (archName)
        {
            "aarch64", "arm64" -> CpuArch.ARM64
            "amd64", "x86_64"  -> CpuArch.X64
            else               -> throw UnsupportedOperationException("不支持的 CPU 架构: $archName")
        }

        return Platform(os, arch)
    }

    /**
     * 确保 yosys 可用, 如果尚未下载则自动下载
     *
     * @return yosys 可执行文件的绝对路径
     * @throws YosysDownloadException 下载或解压失败
     */
    fun ensureYosys(): File
    {
        val platform = detectPlatform()

        // 检查缓存
        val cachedBinary = getCachedYosys(platform)
        if (cachedBinary != null) return cachedBinary

        // 下载并解压
        return downloadAndExtract(platform)
    }

    /**
     * 获取已缓存的 yosys 路径 (不触发下载)
     * @return yosys 路径, 未缓存时返回 null
     */
    fun getCachedYosys(platform: Platform? = null): File?
    {
        val p = platform ?: detectPlatform()
        val binary = File(cacheDir, p.yosysBinaryRelPath)
        return if (binary.exists() && binary.canExecute()) binary else null
    }

    // ─────────────────── 下载逻辑 ───────────────────

    /**
     * 从 GitHub 下载并解压 OSS CAD Suite
     */
    private fun downloadAndExtract(platform: Platform): File
    {
        cacheDir.mkdirs()

        // 1. 查找最新 release 中匹配平台的 asset URL
        val downloadUrl = findAssetUrl(platform)

        // 2. 下载压缩包
        val archiveFile = File(cacheDir, "oss-cad-suite.${platform.archiveExtension}")
        downloadFile(downloadUrl, archiveFile)

        // 3. 解压
        try
        {
            extractArchive(archiveFile, cacheDir, platform)
        }
        finally
        {
            archiveFile.delete()
        }

        // 4. 验证二进制存在
        val binary = File(cacheDir, platform.yosysBinaryRelPath)
        if (!binary.exists())
        {
            throw YosysDownloadException("解压完成但未找到 yosys 二进制文件: ${binary.absolutePath}")
        }

        // 确保可执行权限 (Unix)
        if (platform.os != OsPlatform.WINDOWS)
        {
            binary.setExecutable(true)
        }

        return binary
    }

    /**
     * 查询 GitHub API 获取最新 release 的匹配资源下载地址
     */
    private fun findAssetUrl(platform: Platform): String
    {
        val conn = URI(GITHUB_API).toURL().openConnection() as HttpURLConnection
        conn.connectTimeout = CONNECT_TIMEOUT
        conn.readTimeout = READ_TIMEOUT
        conn.setRequestProperty("Accept", "application/vnd.github.v3+json")
        conn.setRequestProperty("User-Agent", "Verilog-Minecraft-Plugin")

        try
        {
            if (conn.responseCode != 200)
            {
                val errorBody = conn.errorStream?.bufferedReader()?.readText() ?: ""
                throw YosysDownloadException(
                    "GitHub API 请求失败 (HTTP ${conn.responseCode}): $errorBody"
                )
            }

            val body = conn.inputStream.bufferedReader().readText()
            val release = Json.parseToJsonElement(body).jsonObject
            val assets = release["assets"]?.jsonArray
                         ?: throw YosysDownloadException("GitHub release 响应中没有 assets 字段")

            val targetPrefix = "oss-cad-suite-${platform.assetTag}-"
            val targetExt = ".${platform.archiveExtension}"

            for (asset in assets)
            {
                val name = asset.jsonObject["name"]?.jsonPrimitive?.content ?: continue
                if (name.startsWith(targetPrefix) && name.endsWith(targetExt))
                {
                    return asset.jsonObject["browser_download_url"]?.jsonPrimitive?.content
                           ?: throw YosysDownloadException("Asset '$name' 缺少 browser_download_url")
                }
            }

            throw YosysDownloadException(
                "未找到匹配平台 ${platform.assetTag} 的资源。" +
                "可用资源: ${assets.mapNotNull { it.jsonObject["name"]?.jsonPrimitive?.content }}"
            )
        }
        finally
        {
            conn.disconnect()
        }
    }

    /**
     * 下载文件到本地
     */
    private fun downloadFile(url: String, dest: File)
    {
        val conn = URI(url).toURL().openConnection() as HttpURLConnection
        conn.connectTimeout = CONNECT_TIMEOUT
        conn.readTimeout = READ_TIMEOUT
        conn.setRequestProperty("User-Agent", "Verilog-Minecraft-Plugin")
        conn.instanceFollowRedirects = true

        try
        {
            if (conn.responseCode != 200)
            {
                throw YosysDownloadException("下载失败 (HTTP ${conn.responseCode}): $url")
            }

            conn.inputStream.use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var bytesRead: Int
                    while (input.read(buffer).also { bytesRead = it } != -1)
                    {
                        output.write(buffer, 0, bytesRead)
                    }
                }
            }
        }
        finally
        {
            conn.disconnect()
        }
    }

    /**
     * 解压压缩包
     */
    private fun extractArchive(archive: File, destDir: File, platform: Platform)
    {
        when (platform.os)
        {
            OsPlatform.WINDOWS -> extractWindowsExe(archive, destDir)
            else               -> extractTgz(archive, destDir)
        }
    }

    /**
     * 使用系统 tar 解压 .tgz 文件
     */
    private fun extractTgz(archive: File, destDir: File)
    {
        val process = ProcessBuilder("tar", "xzf", archive.absolutePath)
            .directory(destDir)
            .redirectErrorStream(true)
            .start()

        val output = process.inputStream.bufferedReader().readText()
        val exited = process.waitFor()

        if (exited != 0)
        {
            throw YosysDownloadException("tar 解压失败 (退出码: $exited)\n$output")
        }
    }

    /**
     * Windows 平台: OSS CAD Suite 提供自解压 .exe
     * 使用 7z 或直接运行 .exe 解压 (静默模式)
     */
    private fun extractWindowsExe(archive: File, destDir: File)
    {
        // OSS CAD Suite Windows 版是一个自解压的 7z exe
        // 使用 /S /D=<dir> 参数进行静默解压
        val process = ProcessBuilder(archive.absolutePath, "/S", "/D=${destDir.absolutePath}")
            .directory(destDir)
            .redirectErrorStream(true)
            .start()

        val output = process.inputStream.bufferedReader().readText()
        val exited = process.waitFor()

        if (exited != 0)
        {
            throw YosysDownloadException("Windows 自解压失败 (退出码: $exited)\n$output")
        }
    }
}

/** Yosys 下载/解压异常 */
class YosysDownloadException(message: String, cause: Throwable? = null): RuntimeException(message, cause)
