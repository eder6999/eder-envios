package br.eder.envios;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/** Entrega as imagens escolhidas para o WhatsApp, sem dar acesso a outros arquivos. */
public class ImgProvider extends ContentProvider {
    static final String AUTH = "br.eder.envios.img";

    /** Nome do arquivo: imagem do turno (todos) ou foto especial. O turno 0 mantém os nomes antigos. */
    static String name(int t, boolean special) { return (special ? "especial" : "imagem") + (t == 0 ? "" : "_" + t) + ".jpg"; }

    static File file(Context c, int t) { return new File(c.getFilesDir(), name(t, false)); }

    static File special(Context c, int t) { return new File(c.getFilesDir(), name(t, true)); }

    static Uri uri(int t) { return Uri.parse("content://" + AUTH + "/" + name(t, false)); }

    static Uri specialUri(int t) { return Uri.parse("content://" + AUTH + "/" + name(t, true)); }

    /** Só entrega os 6 arquivos conhecidos; qualquer outro nome cai na imagem do bom dia. */
    private File pick(Uri uri) {
        String last = uri.getLastPathSegment();
        for (int t = 0; t < 3; t++) {
            if (name(t, true).equals(last)) return special(getContext(), t);
            if (name(t, false).equals(last)) return file(getContext(), t);
        }
        return file(getContext(), 0);
    }

    @Override public boolean onCreate() { return true; }

    @Override public String getType(Uri uri) { return "image/jpeg"; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(pick(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] args, String sort) {
        File f = pick(uri);
        String[] cols = projection != null ? projection : new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
        MatrixCursor c = new MatrixCursor(cols);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (OpenableColumns.DISPLAY_NAME.equals(cols[i])) row[i] = "bom-dia.jpg";
            else if (OpenableColumns.SIZE.equals(cols[i])) row[i] = f.length();
        }
        c.addRow(row);
        return c;
    }

    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String s, String[] a) { return 0; }
    @Override public int update(Uri uri, ContentValues v, String s, String[] a) { return 0; }
}
