package androidx.media3.datasource;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public final class FileDataSource implements DataSource {
    public static final class Factory implements DataSource.Factory {
        public DataSource createDataSource() { return new FileDataSource(); }
    }
}
