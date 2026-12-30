package cc.joycreator.foldergone;
final class SyncRecord {
    interface Opens { java.io.InputStream open(java.io.File f) throws java.io.IOException; }
    static Opens opens = java.io.FileInputStream::new;
}
