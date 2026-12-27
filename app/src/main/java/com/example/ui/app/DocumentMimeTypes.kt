package com.example.ui.app

/**
 * MIME contracts for document import entry points.
 *
 * Keep these lists centralized so Activity launchers and import UI use
 * the same supported document formats.
 */
internal val MULTI_FORMAT_MIME_TYPES = arrayOf(
    "application/pdf",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/epub+zip",
    "text/plain",
    "image/*"
)

internal val PDF_ONLY_MIME_TYPES = arrayOf("application/pdf")

internal val OFFICE_AND_EPUB_MIME_TYPES = arrayOf(
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "application/vnd.openxmlformats-officedocument.presentationml.presentation",
    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
    "application/epub+zip",
    "application/msword",
    "application/vnd.ms-powerpoint",
    "application/vnd.ms-excel",
    "text/plain"
)
