package com.phototidy.app.data

/** Which photo collection is being tidied. */
enum class Library(val label: String, val short: String) {
    GOOGLE_PHOTOS("Google Photos", "Google Photos"),
    DEVICE("This phone", "Phone"),
    /** Dropbox and OneDrive (direct), plus folders and files picked from any app's storage (Drive, SD card, USB…). */
    CLOUDS("Other clouds", "Clouds"),
    /** Everything read so far, together: copies across the phone, Google Photos and other clouds. */
    ALL("Everything", "All"),
}
