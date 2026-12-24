package app.updroid

/** A newer UpDroid than this one: its number, like "1.3", and its release notes. */
internal data class NewVersion(val name: String, val notes: List<String>)

/** Where UpDroid's own update is, for the panel that shows it. */
internal enum class UpdateStep {
    /** The notes, with Update. */
    READY,
    /** Android wants the user to let UpDroid install apps first. */
    ALLOW,
    DOWNLOADING,
    DOWNLOAD_FAILED,
    INSTALL_FAILED,
}
