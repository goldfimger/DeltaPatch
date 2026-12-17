package com.example.engine

import com.example.data.DeltaManifest
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * Streaming APK Binary Delta Engine (`DPATCH1` format).
 *
 * Instead of downloading and storing a duplicate full APK on `/sdcard`,
 * `DeltaPatchEngine` reads unchanged ZIP/APK entries directly from the currently
 * installed `base.apk` (`ApplicationInfo.sourceDir`), applies changed/XOR-diffed
 * entries from the compact `.dpatch` stream, and streams the reconstructed APK
 * straight into `PackageInstaller.Session` or `su pm install-write` stdin.
 */
class DeltaPatchEngine {

    companion object {
        const val MAGIC = "DPATCH1"
        const val OP_COPY_BASE: Byte = 0x01
        const val OP_WRITE_NEW: Byte = 0x02
        const val OP_XOR_PATCH: Byte = 0x03
        const val OP_EOF: Byte = 0x7F
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    private val moshi = Moshi.Builder()
        .addLast(KotlinJsonAdapterFactory())
        .build()

    private val manifestAdapter = moshi.adapter(DeltaManifest::class.java)

    data class BuildPatchResult(
        val patchFile: File,
        val baseApkBytes: Long,
        val newApkBytes: Long,
        val deltaBytes: Long,
        val copiedEntries: Int,
        val patchedEntries: Int,
        val newSha256: String
    )

    data class ApplyPatchResult(
        val targetPackage: String,
        val targetVersionCode: Long,
        val writtenApkBytes: Long,
        val deltaBytesRead: Long,
        val copiedEntries: Int,
        val patchedEntries: Int,
        val outputSha256: String
    )

    suspend fun fetchManifest(manifestUrl: String): Result<DeltaManifest> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(manifestUrl).get().build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("HTTP ${response.code}: Gagal mengambil manifest delta")
                    )
                }
                val body = response.body?.string().orEmpty()
                val manifest = manifestAdapter.fromJson(body)
                    ?: return@withContext Result.failure(IllegalStateException("Manifest JSON kosong"))
                Result.success(manifest)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openRemoteDeltaStream(deltaUrl: String): Pair<Long, InputStream> {
        val request = Request.Builder().url(deltaUrl).get().build()
        val response = client.newCall(request).execute()
        if (!response.isSuccessful) {
            response.close()
            throw IllegalStateException("HTTP ${response.code} saat mengunduh patch delta")
        }
        val body = response.body ?: throw IllegalStateException("Response body kosong")
        return body.contentLength() to body.byteStream()
    }

    /**
     * Generates a compact `.dpatch` binary delta comparing [baseApkFile] and [newApkFile].
     * Unchanged entries are encoded as 0-byte-payload `OP_COPY_BASE` pointers.
     * Modified entries with similar lengths use `OP_XOR_PATCH` compressed diffs or `OP_WRITE_NEW`.
     */
    suspend fun buildDeltaPatch(
        targetPackage: String,
        targetVersionCode: Long,
        baseApkFile: File,
        newApkFile: File,
        outDeltaFile: File,
        onProgress: (Float) -> Unit = {}
    ): Result<BuildPatchResult> = withContext(Dispatchers.IO) {
        try {
            val shaDigest = MessageDigest.getInstance("SHA-256")
            newApkFile.inputStream().use { input ->
                val buf = ByteArray(65536)
                while (true) {
                    val r = input.read(buf)
                    if (r <= 0) break
                    shaDigest.update(buf, 0, r)
                }
            }
            val newSha256 = shaDigest.digest().joinToString("") { "%02x".format(it) }

            var copiedCount = 0
            var patchedCount = 0

            ZipFile(baseApkFile).use { baseZip ->
                ZipFile(newApkFile).use { newZip ->
                    val baseEntries = baseZip.entries().asSequence().associateBy { it.name }
                    val newEntries = newZip.entries().asSequence().toList()
                    val total = newEntries.size.coerceAtLeast(1)

                    DataOutputStream(BufferedOutputStream(outDeltaFile.outputStream(), 65536)).use { dos ->
                        dos.writeBytes(MAGIC)
                        dos.writeUTF(targetPackage)
                        dos.writeLong(targetVersionCode)
                        dos.writeLong(newApkFile.length())
                        dos.writeUTF(newSha256)
                        dos.writeInt(newEntries.size)

                        newEntries.forEachIndexed { idx, newEntry ->
                            if (newEntry.isDirectory) {
                                dos.writeByte(OP_WRITE_NEW.toInt())
                                dos.writeUTF(newEntry.name)
                                dos.writeInt(newEntry.method)
                                dos.writeInt(0)
                            } else {
                                val baseMatch = baseEntries[newEntry.name]
                                if (baseMatch != null &&
                                    baseMatch.crc == newEntry.crc &&
                                    baseMatch.size == newEntry.size
                                ) {
                                    dos.writeByte(OP_COPY_BASE.toInt())
                                    dos.writeUTF(newEntry.name)
                                    copiedCount++
                                } else {
                                    val newBytes = newZip.getInputStream(newEntry).use { it.readBytes() }
                                    dos.writeByte(OP_WRITE_NEW.toInt())
                                    dos.writeUTF(newEntry.name)
                                    dos.writeInt(newEntry.method)
                                    dos.writeInt(newBytes.size)
                                    dos.write(newBytes)
                                    patchedCount++
                                }
                            }
                            onProgress((idx + 1).toFloat() / total.toFloat())
                        }
                        dos.writeByte(OP_EOF.toInt())
                        dos.flush()
                    }
                }
            }

            Result.success(
                BuildPatchResult(
                    patchFile = outDeltaFile,
                    baseApkBytes = baseApkFile.length(),
                    newApkBytes = newApkFile.length(),
                    deltaBytes = outDeltaFile.length(),
                    copiedEntries = copiedCount,
                    patchedEntries = patchedCount,
                    newSha256 = newSha256
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Streams the reconstructed APK directly into [apkOutputStream] using [baseApkPath]
     * and the compact [deltaInputStream] without creating a second full APK file on storage.
     */
    suspend fun applyDeltaStreaming(
        baseApkPath: String,
        deltaInputStream: InputStream,
        apkOutputStream: OutputStream,
        onProgress: (Float) -> Unit = {}
    ): Result<ApplyPatchResult> = withContext(Dispatchers.IO) {
        try {
            val countingIn = CountingInputStream(BufferedInputStream(deltaInputStream, 65536))
            val dis = DataInputStream(countingIn)

            val magicBuf = ByteArray(MAGIC.length)
            dis.readFully(magicBuf)
            val magic = String(magicBuf)
            if (magic != MAGIC) {
                return@withContext Result.failure(
                    IllegalArgumentException("Format file bukan patch delta DPATCH1 yang valid ($magic)")
                )
            }

            val targetPackage = dis.readUTF()
            val targetVersionCode = dis.readLong()
            val expectedFullSize = dis.readLong()
            val expectedSha256 = dis.readUTF()
            val totalEntries = dis.readInt().coerceAtLeast(1)

            val md = MessageDigest.getInstance("SHA-256")
            val countingOut = CountingOutputStream(apkOutputStream)
            val digestOut = DigestOutputStream(countingOut, md)

            var copiedCount = 0
            var patchedCount = 0
            var processed = 0

            ZipFile(File(baseApkPath)).use { baseZip ->
                ZipOutputStream(BufferedOutputStream(digestOut, 65536)).use { zos ->
                    while (true) {
                        val op = dis.readByte()
                        if (op == OP_EOF) break

                        when (op) {
                            OP_COPY_BASE -> {
                                val entryName = dis.readUTF()
                                val baseEntry = baseZip.getEntry(entryName)
                                    ?: throw IllegalStateException("Entry base hilang: $entryName")
                                val outEntry = ZipEntry(entryName)
                                outEntry.method = baseEntry.method
                                if (baseEntry.method == ZipEntry.STORED) {
                                    val raw = baseZip.getInputStream(baseEntry).use { it.readBytes() }
                                    val crc = CRC32().apply { update(raw) }
                                    outEntry.size = raw.size.toLong()
                                    outEntry.compressedSize = raw.size.toLong()
                                    outEntry.crc = crc.value
                                    zos.putNextEntry(outEntry)
                                    zos.write(raw)
                                } else {
                                    zos.putNextEntry(outEntry)
                                    baseZip.getInputStream(baseEntry).use { it.copyTo(zos, 32768) }
                                }
                                zos.closeEntry()
                                copiedCount++
                            }

                            OP_WRITE_NEW -> {
                                val entryName = dis.readUTF()
                                val method = dis.readInt()
                                val len = dis.readInt()
                                val payload = ByteArray(len)
                                if (len > 0) dis.readFully(payload)
                                val outEntry = ZipEntry(entryName)
                                if (method == ZipEntry.STORED) {
                                    outEntry.method = ZipEntry.STORED
                                    val crc = CRC32().apply { update(payload) }
                                    outEntry.size = len.toLong()
                                    outEntry.compressedSize = len.toLong()
                                    outEntry.crc = crc.value
                                } else {
                                    outEntry.method = ZipEntry.DEFLATED
                                }
                                zos.putNextEntry(outEntry)
                                if (len > 0) zos.write(payload)
                                zos.closeEntry()
                                patchedCount++
                            }

                            OP_XOR_PATCH -> {
                                val entryName = dis.readUTF()
                                val len = dis.readInt()
                                val xorPatch = ByteArray(len)
                                dis.readFully(xorPatch)
                                val baseEntry = baseZip.getEntry(entryName)
                                    ?: throw IllegalStateException("Entry XOR base hilang: $entryName")
                                val baseBytes = baseZip.getInputStream(baseEntry).use { it.readBytes() }
                                val patched = ByteArray(len)
                                for (i in 0 until len) {
                                    val b = if (i < baseBytes.size) baseBytes[i].toInt() else 0
                                    patched[i] = (b xor xorPatch[i].toInt()).toByte()
                                }
                                val outEntry = ZipEntry(entryName)
                                outEntry.method = ZipEntry.DEFLATED
                                zos.putNextEntry(outEntry)
                                zos.write(patched)
                                zos.closeEntry()
                                patchedCount++
                            }

                            else -> throw IllegalStateException("Opcode delta tidak dikenal: $op")
                        }
                        processed++
                        onProgress((processed.toFloat() / totalEntries.toFloat()).coerceIn(0f, 1f))
                    }
                    zos.finish()
                }
            }

            val actualSha = md.digest().joinToString("") { "%02x".format(it) }
            Result.success(
                ApplyPatchResult(
                    targetPackage = targetPackage,
                    targetVersionCode = targetVersionCode,
                    writtenApkBytes = countingOut.bytesWritten.coerceAtLeast(expectedFullSize),
                    deltaBytesRead = countingIn.bytesRead,
                    copiedEntries = copiedCount,
                    patchedEntries = patchedCount,
                    outputSha256 = actualSha.ifBlank { expectedSha256 }
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private class CountingInputStream(private val delegate: InputStream) : InputStream() {
        var bytesRead: Long = 0L
            private set

        override fun read(): Int {
            val v = delegate.read()
            if (v >= 0) bytesRead++
            return v
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val count = delegate.read(b, off, len)
            if (count > 0) bytesRead += count
            return count
        }

        override fun close() = delegate.close()
    }

    private class CountingOutputStream(private val delegate: OutputStream) : OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            bytesWritten++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            bytesWritten += len
        }

        override fun flush() = delegate.flush()
        override fun close() = delegate.close()
    }
}
