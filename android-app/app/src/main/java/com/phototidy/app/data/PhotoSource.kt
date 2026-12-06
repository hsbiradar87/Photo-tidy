package com.phototidy.app.data

/**
 * Where a photo came from. Worked out from the folder it lives in, its file name
 * and the app that saved it (MediaStore OWNER_PACKAGE_NAME).
 */
enum class PhotoSource(val label: String, val folderName: String) {
    CAMERA("Camera", "Camera"),
    WHATSAPP("WhatsApp", "WhatsApp"),
    SCREENSHOT("Screenshots", "Screenshots"),
    DOWNLOAD("Downloads", "Downloads"),
    TELEGRAM("Telegram", "Telegram"),
    INSTAGRAM("Instagram", "Instagram"),
    FACEBOOK("Facebook / Messenger", "Facebook"),
    SNAPCHAT("Snapchat", "Snapchat"),
    BLUETOOTH("Bluetooth / Nearby Share", "Received"),
    EDITED("Edited / Collages", "Edited"),
    OTHER("Other", "Other"),
    TO_DELETE("To delete (review)", "To delete");

    /** Where "Sort into folder" moves photos of this source. */
    val sortedRelativePath: String get() = "$SORTED_ROOT$folderName/"

    companion object {
        const val SORTED_ROOT = "Pictures/Sorted/"
        const val TO_DELETE_PATH = "Pictures/To delete/"
    }
}

object SourceDetector {
    private val waName = Regex("^img-\\d{8}-wa\\d+.*", RegexOption.IGNORE_CASE)
    private val cameraName = Regex("^(img|vid|pxl|dsc|dscn|photo|mvimg)[_-]?\\d{8}.*", RegexOption.IGNORE_CASE)
    private val cameraPackages = setOf(
        "com.android.camera", "com.android.camera2", "com.google.android.googlecamera",
        "com.sec.android.app.camera", "com.oneplus.camera", "com.oplus.camera",
        "com.huawei.camera", "com.motorola.camera3", "com.mediatek.camera",
        "org.codeaurora.snapcam", "com.miui.camera",
    )

    fun detect(relativePath: String?, displayName: String, ownerPackage: String?): PhotoSource {
        val p = (relativePath ?: "").lowercase()
        val n = displayName.lowercase()
        val owner = (ownerPackage ?: "").lowercase()

        // Folders this app manages itself.
        if (p.startsWith(PhotoSource.TO_DELETE_PATH.lowercase())) return PhotoSource.TO_DELETE
        if (p.startsWith(PhotoSource.SORTED_ROOT.lowercase())) {
            val sub = p.removePrefix(PhotoSource.SORTED_ROOT.lowercase()).substringBefore('/')
            PhotoSource.entries.firstOrNull { it.folderName.lowercase() == sub }?.let { return it }
        }

        return when {
            "whatsapp" in p || owner.startsWith("com.whatsapp") || waName.matches(n) -> PhotoSource.WHATSAPP
            "telegram" in p || owner == "org.telegram.messenger" -> PhotoSource.TELEGRAM
            "instagram" in p || owner == "com.instagram.android" -> PhotoSource.INSTAGRAM
            "facebook" in p || "messenger" in p || owner.startsWith("com.facebook") -> PhotoSource.FACEBOOK
            "snapchat" in p || owner == "com.snapchat.android" -> PhotoSource.SNAPCHAT
            "screenshot" in p || n.startsWith("screenshot") -> PhotoSource.SCREENSHOT
            p.startsWith("download") || "/download/" in p -> PhotoSource.DOWNLOAD
            "bluetooth" in p || "nearby" in p || "quick share" in p -> PhotoSource.BLUETOOTH
            p.startsWith("dcim/camera") || p.startsWith("camera/") || owner in cameraPackages || cameraName.matches(n) -> PhotoSource.CAMERA
            "edited" in p || "collage" in p || "snapseed" in p || "restored" in p -> PhotoSource.EDITED
            else -> PhotoSource.OTHER
        }
    }
}
