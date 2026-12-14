package com.seulgae.odyssey.app.backup.ui

import android.content.ContentResolver
import android.net.Uri
import com.seulgae.odyssey.app.backup.BackupCodec
import com.seulgae.odyssey.app.backup.BackupException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** 저장소 접근 프레임워크(SAF)로 고른 파일을 읽고 쓰는 얇은 계층. 모두 IO 스레드에서 한다. */
class BackupFileIo(private val resolver: ContentResolver) {
    suspend fun read(uri: Uri): String = withContext(Dispatchers.IO) {
        val input = resolver.openInputStream(uri) ?: throw IOException("파일을 열 수 없어요")
        input.use {
            // 백업 파일은 아무리 커도 수 MB라서, 터무니없이 큰 파일은 읽지 않고 거절한다.
            val bytes = it.readNBytes(MAX_BYTES + 1)
            if (bytes.size > MAX_BYTES) throw BackupException(BackupCodec.NOT_BACKUP)
            String(bytes, Charsets.UTF_8)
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
