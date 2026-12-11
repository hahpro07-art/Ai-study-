package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "pdf_files",
    indices = [Index(value = ["subjectId", "sortOrder"])]
)
data class PdfFileEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val displayName: String,
    val localPath: String,
    val pageCount: Int,
    val fileSizeBytes: Long,
    val sortOrder: Int,
    val lastReadPage: Int = 1,
    val diagramPageNumbersCsv: String = "",
    val ocrApplied: Boolean = false,
    val status: String = "READY", // READY, PROCESSING, ERROR
    val errorMessage: String = "",
    val addedAtMillis: Long = System.currentTimeMillis(),
    val docFormat: String = "PDF", // PDF, DOCX, PPTX, EPUB, TXT, IMAGE
    val contentHash: String = "",
    val isTrashed: Boolean = false,
    val trashedAtMillis: Long = 0L,
    val documentKind: String = "PDF" // PDF, QUICK_NOTE, WHITEBOARD, NOTEBOOK, IMAGE, OFFICE, EPUB
) {
    fun diagramPages(): Set<Int> =
        diagramPageNumbersCsv.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .toSet()
}

@Entity(
    tableName = "pdf_pages",
    foreignKeys = [
        ForeignKey(
            entity = PdfFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["pdfFileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["pdfFileId", "pageNumber"], unique = true),
        Index(value = ["subjectId"])
    ]
)
data class PdfPageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectId: String,
    val pdfFileId: String,
    val fileName: String,
    val pageNumber: Int, // 1-based
    val extractedText: String,
    val headings: String = "",
    val hasDiagramOrImage: Boolean = false,
    val ocrProcessed: Boolean = false,
    val pageHash: String = ""
)

@Entity(
    tableName = "pdf_chunks",
    foreignKeys = [
        ForeignKey(
            entity = PdfFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["pdfFileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["pdfFileId"])
    ]
)
data class PdfChunkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectId: String,
    val pdfFileId: String,
    val fileName: String,
    val pageNumber: Int, // 1-based
    val chunkIndex: Int,
    val text: String,
    val normalizedText: String
)

@Entity(
    tableName = "pdf_annotations",
    foreignKeys = [
        ForeignKey(
            entity = PdfFileEntity::class,
            parentColumns = ["id"],
            childColumns = ["pdfFileId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["pdfFileId", "pageNumber"]),
        Index(value = ["subjectId"])
    ]
)
data class PdfAnnotationEntity(
    @PrimaryKey val id: String,
    val subjectId: String,
    val pdfFileId: String,
    val pageNumber: Int, // 1-based
    val toolType: String,
    val colorArgb: Long,
    val strokeWidthNorm: Float,
    val opacity: Float,
    val pointsJson: String,
    val isUnderlineMarkup: Boolean = false,
    val isStrikethroughMarkup: Boolean = false,
    val isStickyNote: Boolean = false,
    val noteTitle: String = "",
    val anchoredText: String = "",
    val textSnippet: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pdf_reading_positions",
    indices = [
        Index(value = ["subjectId"]),
        Index(value = ["lastOpenedAtMillis"])
    ]
)
data class PdfReadingPositionEntity(
    @PrimaryKey val documentId: String,
    val subjectId: String,
    val pageNumber: Int = 1,
    val visiblePageNumber: Int = 1,
    val scrollOffsetPx: Int = 0,
    val scrollOffsetFraction: Float = 0f,
    val horizontalOffsetPx: Int = 0,
    val zoomScale: Float = 1f,
    val lastOpenedAtMillis: Long = System.currentTimeMillis()
)

