package com.fadcam.joyfolder.android;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import com.fadcam.joyfolder.JoyFs;
import com.fadcam.joyfolder.Placement;

import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@link JoyFs} over a folder the user picked with Android's system picker (a SAF "tree").
 *
 * <p>Document ids are looked up by walking names from the root and remembered, so a path costs
 * one query per level once. Any rename, move or delete forgets what it may have invalidated.</p>
 */
public final class SafJoyFs implements JoyFs {

    private static final String[] COLUMNS = {
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_LAST_MODIFIED};

    private final ContentResolver resolver;
    private final Uri tree;
    private final String rootId;
    private final Map<String, String> idByPath = new HashMap<>();

    public SafJoyFs(Context context, Uri treeUri) {
        this.resolver = context.getApplicationContext().getContentResolver();
        this.tree = treeUri;
        this.rootId = DocumentsContract.getTreeDocumentId(treeUri);
        idByPath.put("", rootId);
    }

    /** The picked tree: another folder, or the same name on another card, is another tree. */
    @Override
    public String place() {
        return tree.toString();
    }

    /** Only the phone's own storage and its cards have paths. */
    @Override
    public String diskPath() {
        return "com.android.externalstorage.documents".equals(tree.getAuthority()) ? com.fadcam.joyfolder.StorageIds.diskPath(rootId) : null;
    }

    /** Android notes when it gave the lasting permission, which is when the folder was picked (the last time). */
    @Override
    public long pickedAt() {
        for (android.content.UriPermission p : resolver.getPersistedUriPermissions()) {
            if (p.getUri().equals(tree)) return p.getPersistedTime();
        }
        return 0;
    }

    public Uri treeUri() {
        return tree;
    }

    /** A content URI for the file at {@code rel} that carries the folder's permission, or null. */
    public Uri documentUri(String rel) throws IOException {
        String id = idOf(rel);
        return id == null ? null : DocumentsContract.buildDocumentUriUsingTree(tree, id);
    }

    /**
     * The path of a document URI inside this folder, or null when it is not inside it. Lets a
     * project that already points into the folder be written back with folder-relative paths.
     */
    public String relOf(Uri uri) {
        if (uri == null || !"content".equals(uri.getScheme())
                || tree.getAuthority() == null || !tree.getAuthority().equals(uri.getAuthority())) {
            return null;
        }
        String docId;
        try {
            docId = DocumentsContract.getDocumentId(uri);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (docId == null) return null;
        if (docId.equals(rootId)) return "";
        // Phone storage and SD cards use path ids: "primary:Joy Creator/Lecture 3.mp4".
        if (rootId.endsWith(":") && docId.startsWith(rootId)) return docId.substring(rootId.length());
        return docId.startsWith(rootId + "/") ? docId.substring(rootId.length() + 1) : null;
    }

    // ── lookups ──────────────────────────────────────────────────────────

    private synchronized String idOf(String rel) throws IOException {
        if (rel == null) rel = "";
        String cached = idByPath.get(rel);
        if (cached != null) return cached;
        List<Row> kids = children(Placement.parentOf(rel));
        if (kids == null) return null;
        String name = Placement.nameOf(rel);
        String id = null;
        for (Row r : kids) {   // the whole listing is kept: asked for 2,000 files one by one it was made 2,000 times
            idByPath.put(Placement.join(Placement.parentOf(rel), r.name), r.id);
            if (r.name.equals(name)) id = r.id;
        }
        return id;
    }

    /**
     * What is in a folder, or null when there is no such folder. A remembered address outlives its folder: deleted in a file
     * manager while the app was open, "Trip" gave no answer from then on, and nothing could be put back or saved there until
     * the app was closed (12-24). It is looked for again from above; one that is there and does not answer is still an error.
     */
    private synchronized List<Row> children(String relDir) throws IOException {
        String id = idOf(relDir);
        if (id == null) return null;
        try {
            return query(id);
        } catch (IOException e) {
            if (relDir == null || relDir.isEmpty()) throw e;
            forget(relDir);
            String again = idOf(relDir);
            if (again == null) return null;
            if (again.equals(id)) throw e;
            return query(again);
        }
    }

    private synchronized void forget(String rel) {
        String prefix = rel + "/";
        idByPath.keySet().removeIf(p -> p.equals(rel) || p.startsWith(prefix));
    }

    private static final class Row {
        String id, name, mime;
        long size, modified;
    }

    private List<Row> query(String parentId) throws IOException {
        List<Row> out = new ArrayList<>();
        Uri kids = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId);
        try (Cursor c = resolver.query(kids, COLUMNS, null, null, null)) {
            if (c == null) throw new IOException("Joy Creator folder gave no answer");   // not an empty folder (JF-gone)
            while (c.moveToNext()) {
                Row r = new Row();
                r.id = c.getString(0);
                r.name = c.getString(1);
                r.mime = c.getString(2);
                r.size = c.isNull(3) ? 0 : c.getLong(3);
                r.modified = c.isNull(4) ? 0 : c.getLong(4);
                out.add(r);
            }
        } catch (SecurityException | IllegalArgumentException e) {
            throw new IOException("Joy Creator folder is not reachable: " + e.getMessage(), e);
        }
        return out;
    }

    private static boolean isDir(Row r) {
        return Document.MIME_TYPE_DIR.equals(r.mime);
    }

    // ── JoyFs ────────────────────────────────────────────────────────────

    @Override
    public List<Entry> list(String relDir) throws IOException {
        List<Entry> out = new ArrayList<>();
        List<Row> kids = children(relDir);
        if (kids == null) return out;
        for (Row r : kids) {
            synchronized (this) {
                idByPath.put(Placement.join(relDir, r.name), r.id);
            }
            out.add(new Entry(r.name, isDir(r), r.size, r.modified));
        }
        return out;
    }

    @Override
    public Entry stat(String rel) throws IOException {
        if (rel == null || rel.isEmpty()) return new Entry("", true, 0, 0);
        List<Row> kids = children(Placement.parentOf(rel));
        if (kids == null) return null;
        String name = Placement.nameOf(rel);
        for (Row r : kids) {
            if (r.name.equals(name)) {
                synchronized (this) {
                    idByPath.put(rel, r.id);
                }
                return new Entry(r.name, isDir(r), r.size, r.modified);
            }
        }
        synchronized (this) {
            idByPath.remove(rel);
        }
        return null;
    }

    @Override
    public InputStream open(String rel) throws IOException {
        Uri uri = documentUri(rel);
        if (uri == null) throw new FileNotFoundException(rel);
        InputStream in = resolver.openInputStream(uri);
        if (in == null) throw new FileNotFoundException(rel);
        return in;
    }

    @Override
    public OutputStream create(String rel) throws IOException {
        String dir = Placement.parentOf(rel);
        String name = Placement.nameOf(rel);
        mkdirs(dir);
        Uri uri = documentUri(rel);
        if (uri == null) {
            Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, idOf(dir));
            // octet-stream: the provider must not append an ending of its own choosing.
            uri = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name);
            if (uri == null) throw new IOException("Could not create " + rel);
            if (stat(rel) == null) {
                // Some providers adjust the name on creation ("x (1).png"). Put it back exactly.
                Uri fixed = null;
                try {
                    fixed = DocumentsContract.renameDocument(resolver, uri, name);
                } catch (IllegalStateException | IllegalArgumentException ignored) {
                }
                if (fixed != null) uri = fixed;
                forget(rel);
                if (stat(rel) == null) {
                    DocumentsContract.deleteDocument(resolver, uri);
                    throw new IOException("The folder would not keep the name " + name);
                }
                uri = documentUri(rel);
            }
        }
        final ParcelFileDescriptor pfd = resolver.openFileDescriptor(uri, "rwt");
        if (pfd == null) throw new IOException("Could not open " + rel);
        final FileOutputStream fos = new FileOutputStream(pfd.getFileDescriptor());
        // Sync before close, so a rename that follows never exposes empty bytes.
        return new java.io.FilterOutputStream(fos) {
            @Override public void write(byte[] b, int off, int len) throws IOException { fos.write(b, off, len); }
            @Override public void close() throws IOException {
                try {
                    fos.flush();
                    fos.getFD().sync();
                } finally {
                    fos.close();
                    pfd.close();
                }
            }
        };
    }

    /** BR-slow: create, write and rename by document address: no listing of the folder, only the new file is asked about. */
    @Override
    public Entry writeNew(String rel, byte[] data) throws IOException {
        String dir = Placement.parentOf(rel);
        String name = Placement.nameOf(rel);
        mkdirs(dir);
        Uri parent = DocumentsContract.buildDocumentUriUsingTree(tree, idOf(dir));
        Uri uri = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name + ".joytmp");
        if (uri == null) throw new IOException("Could not create " + rel);
        boolean done = false;
        try {
            try (ParcelFileDescriptor pfd = resolver.openFileDescriptor(uri, "rwt")) {
                if (pfd == null) throw new IOException("Could not open " + rel);
                try (FileOutputStream out = new FileOutputStream(pfd.getFileDescriptor())) {
                    out.write(data);
                    out.flush();
                    out.getFD().sync();
                }
            }
            Uri renamed = DocumentsContract.renameDocument(resolver, uri, name);
            if (renamed != null) uri = renamed;
            try (Cursor c = resolver.query(uri, COLUMNS, null, null, null)) {
                // A provider may adjust a name ("x (1)"): that is not the file that was asked for.
                if (c == null || !c.moveToFirst() || !name.equals(c.getString(1))) throw new IOException("The folder would not keep the name " + name);
                synchronized (this) {
                    idByPath.put(rel, c.getString(0));
                }
                done = true;
                return new Entry(name, false, c.isNull(3) ? 0 : c.getLong(3), c.isNull(4) ? 0 : c.getLong(4));
            }
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw new IOException("Could not write " + rel + ": " + e.getMessage(), e);
        } finally {
            if (!done) try { DocumentsContract.deleteDocument(resolver, uri); } catch (Exception ignored) { }
        }
    }

    @Override
    public boolean rename(String rel, String newName) throws IOException {
        String dir = Placement.parentOf(rel);
        if (stat(Placement.join(dir, newName)) != null) return false;
        Uri uri = documentUri(rel);
        if (uri == null) return false;
        Uri renamed;
        try {
            renamed = DocumentsContract.renameDocument(resolver, uri, newName);
        } catch (IllegalStateException | IllegalArgumentException e) {
            return false;
        }
        forget(rel);
        if (stat(Placement.join(dir, newName)) != null) return true;
        // Android gave it another name than asked ("Name (1)", or a long one cut short): put the old one back, so
        // "couldn't rename it" is true and nothing that names the file is left pointing at nothing (edge hunt 12-22).
        if (renamed != null) {
            try {
                DocumentsContract.renameDocument(resolver, renamed, Placement.nameOf(rel));
            } catch (IllegalStateException | IllegalArgumentException | IOException e) {
                android.util.Log.w("SafJoyFs", "a refused rename could not be taken back", e);
            }
            forget(rel);
        }
        return false;
    }

    @Override
    public boolean move(String rel, String newParentRel) throws IOException {
        String name = Placement.nameOf(rel);
        if (stat(Placement.join(newParentRel, name)) != null) return false;
        mkdirs(newParentRel);
        Uri uri = documentUri(rel);
        if (uri == null) return false;
        Uri from = DocumentsContract.buildDocumentUriUsingTree(tree, idOf(Placement.parentOf(rel)));
        Uri to = DocumentsContract.buildDocumentUriUsingTree(tree, idOf(newParentRel));
        Uri moved = null;
        try {
            moved = DocumentsContract.moveDocument(resolver, uri, from, to);
        } catch (UnsupportedOperationException | IllegalStateException | IllegalArgumentException e) {
            moved = null;
        }
        forget(rel);
        if (moved != null) return true;
        // Providers without move support: copy, then delete the original (files only).
        Entry e = stat(rel);
        if (e == null || e.dir) return false;
        String target = Placement.join(newParentRel, name);
        long copied = 0;
        try (InputStream in = open(rel); OutputStream out = create(target)) {
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
                copied += n;
            }
        } catch (IOException | RuntimeException x) {   // no room: the half copy goes, the file stays where it was
            try { delete(target); } catch (IOException | RuntimeException ignored) { }
            throw x;
        }
        if (e.size > 0 && copied < e.size) {           // the whole file, or nothing: never delete the original for a part of it
            delete(target);
            return false;
        }
        return delete(rel);
    }

    /** LIB-HUNT: by document address, with one question about the one file instead of a listing of the folder before and after each step. */
    @Override
    public boolean moveAs(String rel, String newParentRel, String newName) throws IOException {
        if (idOf(newParentRel) == null) mkdirs(newParentRel);
        String was = Placement.nameOf(rel);
        Uri uri = documentUri(rel);
        if (uri == null) return false;
        String fromId = idOf(Placement.parentOf(rel)), toId = idOf(newParentRel);
        if (fromId == null || toId == null) return false;
        Uri at = uri;
        boolean done = false;
        try {
            if (!was.equals(newName)) {
                Uri renamed = DocumentsContract.renameDocument(resolver, uri, newName);
                if (renamed != null) at = renamed;
            }
            // Android may have given it another name than asked ("x (1)"): then it goes back, and the slower way decides.
            if (newName.equals(nameNow(at))) {
                Uri moved = DocumentsContract.moveDocument(resolver, at,
                        DocumentsContract.buildDocumentUriUsingTree(tree, fromId), DocumentsContract.buildDocumentUriUsingTree(tree, toId));
                if (moved != null) {
                    done = true;
                    forget(rel);
                    synchronized (this) {
                        idByPath.put(Placement.join(newParentRel, newName), DocumentsContract.getDocumentId(moved));
                    }
                }
            }
        } catch (UnsupportedOperationException | IllegalStateException | IllegalArgumentException e) {
            done = false;   // no such move here, or the name is taken after all
        } catch (SecurityException e) {
            throw new IOException("Joy Creator folder is not reachable: " + e.getMessage(), e);
        } finally {
            if (!done) {
                forget(rel);
                if (!at.equals(uri)) {
                    try {
                        DocumentsContract.renameDocument(resolver, at, was);
                    } catch (Exception e) {
                        android.util.Log.w("SafJoyFs", "a file that could not be moved kept its new name", e);
                    }
                }
            }
        }
        return done || JoyFs.super.moveAs(rel, newParentRel, newName);
    }

    /** What the file at this address is called now, or null. */
    private String nameNow(Uri uri) {
        try (Cursor c = resolver.query(uri, new String[]{Document.COLUMN_DISPLAY_NAME}, null, null, null)) {
            return c != null && c.moveToFirst() ? c.getString(0) : null;
        } catch (IllegalArgumentException gone) {   // how some phones say that there is no such file
            return null;
        }
    }

    @Override
    public void mkdirs(String relDir) throws IOException {
        if (relDir == null || relDir.isEmpty()) return;
        String known = idOf(relDir);
        if (known != null) {
            if (nameNow(DocumentsContract.buildDocumentUriUsingTree(tree, known)) != null) return;
            forget(relDir);   // deleted by another app since; made again below
        }
        String parent = Placement.parentOf(relDir);
        mkdirs(parent);
        // "clips" made again on a PC is this phone's "Clips": asked for a second one, Android makes "Clips (1)" (12-24).
        for (Row r : query(idOf(parent))) {
            if (isDir(r) && r.name.equalsIgnoreCase(Placement.nameOf(relDir))) {
                synchronized (this) {
                    idByPath.put(relDir, r.id);
                }
                return;
            }
        }
        Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(tree, idOf(parent));
        Uri made = DocumentsContract.createDocument(resolver, parentUri, Document.MIME_TYPE_DIR, Placement.nameOf(relDir));
        if (made == null) throw new IOException("Could not create folder " + relDir);
        synchronized (this) {
            idByPath.put(relDir, DocumentsContract.getDocumentId(made));
        }
    }

    @Override
    public boolean delete(String rel) throws IOException {
        Uri uri = documentUri(rel);
        if (uri == null) return false;
        boolean ok;
        try {
            ok = DocumentsContract.deleteDocument(resolver, uri);
        } catch (IllegalStateException | IllegalArgumentException e) {
            ok = false;
        }
        forget(rel);
        return ok;
    }
}
