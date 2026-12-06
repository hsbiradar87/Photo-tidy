package com.phototidy.app.data

/** Which photo collection is being tidied. More clouds can be added here later. */
enum class Library(val label: String) {
    GOOGLE_PHOTOS("Google Photos"),
    DEVICE("This phone"),
}
