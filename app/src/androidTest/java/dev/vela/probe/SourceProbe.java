package dev.vela.probe;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;
import android.os.Process;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** Separate Android test app UID. The only reachable destination is the emulator's host alias. */
public final class SourceProbe extends ContentProvider {
    @Override public boolean onCreate() { return true; }

    @Override public Bundle call(String method, String host, Bundle extras) {
        if (getContext().getPackageManager().checkSignatures(Binder.getCallingUid(), Process.myUid())
                != PackageManager.SIGNATURE_MATCH) throw new SecurityException();
        int port = extras == null ? 0 : extras.getInt("port");
        if (!"probe".equals(method) || host == null || !host.matches("[a-z0-9.-]{1,253}") ||
                port < 1 || port > 65535) throw new IllegalArgumentException("Invalid lab target");
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("10.0.2.2", port), 15000);
            socket.setSoTimeout(15000);
            String request = "GET / HTTP/1.0\r\nHost: " + host + "\r\n\r\n";
            socket.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
            try (BufferedReader response = new BufferedReader(new InputStreamReader(
                    socket.getInputStream(), StandardCharsets.US_ASCII))) {
                String header;
                while ((header = response.readLine()) != null && !header.isEmpty()) {
                    // The reporter returns one address after the HTTP headers.
                }
                String source = response.readLine();
                if (source == null) throw new IOException("Missing response");
                Bundle result = new Bundle();
                result.putString("source", source.trim());
                result.putInt("uid", Process.myUid());
                return result;
            }
        } catch (IOException e) {
            throw new IllegalStateException("Lab reporter failed", e);
        }
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection, String[] args, String order) { throw new UnsupportedOperationException(); }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { throw new UnsupportedOperationException(); }
    @Override public int delete(Uri uri, String where, String[] args) { throw new UnsupportedOperationException(); }
    @Override public int update(Uri uri, ContentValues values, String where, String[] args) { throw new UnsupportedOperationException(); }
}
