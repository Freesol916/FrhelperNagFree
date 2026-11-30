package io.github.freesol916.frhelper.nagfree;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/**
 * 只读开关 provider：目标进程通过 ContentResolver.call 读取布尔开关。
 * 没有写入口，query/insert 全部返回空。
 */
public class ConfigProvider extends ContentProvider {

    public static final String AUTHORITY = "io.github.freesol916.frhelper.nagfree.config";
    public static final String METHOD_GET = "get";
    public static final String KEY_NAG_FREE = "nagfree";
    public static final String KEY_VIP = "vip";

    static final String PREFS = "settings";
    static final String PREF_NAG_FREE = "nagfree";
    static final String PREF_VIP = "vip";

    @Override
    public boolean onCreate() {
        return true;
    }

        @Override
    public Bundle call(String method, String arg, Bundle extras) {
        Bundle out = new Bundle();
        Context ctx = getContext();
        SharedPreferences sp = ctx == null ? null : ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        out.putBoolean(KEY_NAG_FREE, sp == null || sp.getBoolean(PREF_NAG_FREE, true));
        out.putBoolean(KEY_VIP, sp == null || sp.getBoolean(PREF_VIP, true));
        return out;
    }

        @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

        @Override
    public String getType(Uri uri) {
        return null;
    }

        @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection,
                      String[] selectionArgs) {
        return 0;
    }
}
