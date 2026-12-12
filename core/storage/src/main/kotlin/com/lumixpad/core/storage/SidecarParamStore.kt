package com.lumixpad.core.storage

import com.lumixpad.core.model.EditParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 非破坏性调色参数栈持久化（Sidecar JSON），绝不改写松下原始 .RW2 文件。
 */
class SidecarParamStore(private val sidecarDir: File) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun load(photoId: String): EditParams = withContext(Dispatchers.IO) {
        val file = File(sidecarDir, "$photoId.lumix.json")
        if (!file.exists()) return@withContext EditParams()
        runCatching { json.decodeFromString<EditParams>(file.readText()) }
            .getOrDefault(EditParams())
    }

    suspend fun saveAtomic(photoId: String, params: EditParams) = withContext(Dispatchers.IO) {
        sidecarDir.mkdirs()
        val target = File(sidecarDir, "$photoId.lumix.json")
        val tmp = File(sidecarDir, "$photoId.lumix.json.tmp")
        tmp.writeText(json.encodeToString(params))
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    }
}
