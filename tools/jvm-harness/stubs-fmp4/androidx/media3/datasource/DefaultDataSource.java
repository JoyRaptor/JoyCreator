package androidx.media3.datasource;

/** Harness stand-in (run-fmp4open.sh ONLY). */
public final class DefaultDataSource implements DataSource {
    public static final class Factory implements DataSource.Factory {
        public Factory(android.content.Context c) {}
        public DataSource createDataSource() { return new DefaultDataSource(); }
    }
}
