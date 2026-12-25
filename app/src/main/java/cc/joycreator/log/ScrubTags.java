package cc.joycreator.log;

/** Who in the app writes lines that hold a person's words, names or place ({@link Scrub}), by the tag they write under. */
final class ScrubTags {

    private ScrubTags() { }

    static final String[] SILENT = {"Prompter", "QRScanner", "TextObject", "TextEditorActivity", "DocRead", "JoybotEyes", "JoybotSay",
            "JoybotTool", "JoybotDone", "LibraryDoor", "Microphone"};

    static final String[] NAMING = {"AIToolExecutor", "AnnotationPage", "AnnotationService", "AnnotationStateManager", "AvatarRoom",
            "AvatarStudio", "DeleteLayerCommand", "DetectStore", "DocEdit", "DocLinks", "DocLookShelf", "EditStackStore",
            "FileOperationManager", "FileOperationService", "FileRenamed", "FontLibrary", "HalfDone", "JoyTrashBridge", "JoybotJobs",
            "LayerPanelOverlay", "LibraryActions", "LibraryArrivals", "LibraryEditCopies", "LibraryFolder", "LibraryMoveSheet",
            "LibraryOpener", "PlayerActivity", "PlayerEdits", "ProjectBundle", "ProjectFileManager", "ProjectStorage",
            "PackSupplies", "RecordsAdapter", "RecordsDeletionService", "RecordsFragment", "StoryBoard", "StudioMirror", "ThemeLibrary", "TrashCovers",
            "TrashFragment", "TrashManager", "TrashManagerClassic", "TrashSource", "UndoManager", "VisLabRoom", "VisLabSession",
            "VisPackElements", "VisPackLooks", "VoiceFolderCopy", "VoiceShareRow", "WatchRecordsFragment"};

    /** After these a name comes, whoever says it. */
    static final String[] THEN_A_NAME = {"Opened read-only", "INTEGRITY missing", "skip, no duration for", "Watermark text"};

    /** Before these a name stands. */
    static final String[] AFTER_A_NAME = {" follows the folder"};

    static final String[] PLACES = {"GeotagHelper", "LocationHelper", "LocationGeocoder", "SensorDataProvider"};
}