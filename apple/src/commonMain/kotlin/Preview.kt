package knowra

import com.example.data.local.PdfFileEntity
import com.example.data.remote.StudySubject
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Private per-account metadata. Cloud subjects are supplied by Firestore only. */
@Serializable
internal data class DeviceLibrary(
    val subjects: List<StudySubject> = emptyList(),
    val documents: List<PdfFileEntity> = emptyList(),
    val folders: String = "[]"
) {
    fun replace(file: PdfFileEntity) = copy(documents = documents.filterNot { it.id == file.id } + file)
    fun encode() = Json.encodeToString(this)
    companion object {
        fun decode(value: String): DeviceLibrary =
            if (value.isBlank()) DeviceLibrary() else Json.decodeFromString<DeviceLibrary>(value)
    }
}
