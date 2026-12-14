package com.seulgae.odyssey.app.backup.ui

import android.content.ContentResolver
import android.net.Uri
import com.seulgae.odyssey.app.backup.BackupCodec
import com.seulgae.odyssey.app.backup.BackupException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException

/** 저장소 접근 프레임워크(SAF)로 고른 파일을 읽고 쓰는 얇은 계층. 모두 IO 스레드에서 한다. */
class BackupFileIo(private val resolver: ContentResolver) {
    suspend fun read(uri: Uri): String = withContext(Dispatchers.IO) {
        val input = resolver.openInputStream(uri) ?: throw IOException("파일을 열 수 없어요")
        input.use {
            // 백업 파일은 아무리 커도 수 MB라서, 터무니없이 큰 파일은 읽지 않고 거절한다.
            // readNBytes는 API 33부터라 직접 읽는다.
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8 * 1024)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                if (out.size() + n > MAX_BYTES) throw BackupException(BackupCodec.NOT_BACKUP)
                out.write(buffer, 0, n)
            }
            String(out.toByteArray(), Charsets.UTF_8)
        }
    }

    suspend fun write(uri: Uri, text: String) = withContext(Dispatchers.IO) {
        // "wt": 기존 내용을 비우고 쓴다.
        val output = resolver.openOutputStream(uri, "wt") ?: throw IOException("파일을 열 수 없어요")
        output.use { it.write(text.toByteArray(Charsets.UTF_8)) }
    }

    private companion object {
        const val MAX_BYTES = 50 * 1024 * 1024
    }
}
