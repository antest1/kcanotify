package com.antest1.kcanotify;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.database.sqlite.SQLiteStatement;
import android.os.Looper;
import android.util.Log;

import com.antest1.kcanotify.sniffer.KcaSnifferLog;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.google.gson.stream.JsonReader;

import org.json.JSONObject;

import java.io.StringReader;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static android.R.attr.timeZone;
import static android.R.attr.value;
import static android.icu.lang.UCharacter.GraphemeClusterBreak.L;
import static com.antest1.kcanotify.KcaApiData.kcQuestInfoData;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_APIMAPINFO;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_BASICIFNO;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_DECKPORT;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_EXPCRNT;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_EXPTDAY;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_EXPTIME;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_KDOCKDATA;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_LABSIFNO;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_MATERIALS;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_NDOCKDATA;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_QUESTNCHK;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_SHIPIFNO;
import static com.antest1.kcanotify.KcaConstants.DB_KEY_USEITEMS;
import static com.antest1.kcanotify.KcaConstants.ERROR_TYPE_DB;
import static com.antest1.kcanotify.KcaConstants.ERROR_TYPE_VPN;
import static com.antest1.kcanotify.KcaConstants.KCA_API_RESOURCE_URL;
import static com.antest1.kcanotify.KcaConstants.KCANOTIFY_QTDB_VERSION;
import static com.antest1.kcanotify.KcaUtils.getJapanCalendarInstance;
import static com.antest1.kcanotify.KcaUtils.getJapanSimpleDataFormat;
import static com.antest1.kcanotify.KcaUtils.getStringFromException;

public class KcaDBHelper extends SQLiteOpenHelper {
    private Context context;
    private static final String db_name = "kcanotify_db";
    private static final String table_name = "kca_userdata";
    private static final String error_table_name = "kca_errorlog";
    private static final String resver_table_name = "kca_resver";
    private static final String slotitem_table_name = "kca_slotitem";
    private static final String questlist_table_name = "kca_questlist";

    private KcaQuestTracker qt;

    // time spent in putValue and putBulkItemValue on the main thread, for slow packet logs
    private static long mainThreadWriteNanos = 0;

    public static long getMainThreadWriteNanos() {
        return mainThreadWriteNanos;
    }

    private static void addMainThreadWriteTime(long startNanos) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            mainThreadWriteNanos += System.nanoTime() - startNanos;
        }
    }

    // values the server sends again (at port, login or the sortie menu) are written off the calling thread.
    // one lost when the process is killed before it is written comes back with the next packet
    private static final Set<String> WRITE_BEHIND_KEYS = new HashSet<>(Arrays.asList(
            DB_KEY_SHIPIFNO, DB_KEY_DECKPORT, DB_KEY_NDOCKDATA, DB_KEY_MATERIALS, DB_KEY_BASICIFNO,
            DB_KEY_USEITEMS, DB_KEY_KDOCKDATA, DB_KEY_APIMAPINFO, DB_KEY_LABSIFNO));
    private static final KcaWriteQueue writeQueue = new KcaWriteQueue(Executors.newSingleThreadExecutor());

    // waits until the values written off the calling thread are in the DB, e.g. before copying the DB file
    public static void flushWrites() throws InterruptedException {
        writeQueue.flush();
    }

    public KcaDBHelper(Context context, SQLiteDatabase.CursorFactory factory, int version) {
        super(context, db_name, factory, version);
        qt = new KcaQuestTracker(context, null, KCANOTIFY_QTDB_VERSION);
        this.context = context;
    }

    public static String getName() {
        return db_name;
    }

    public Context getContext() {
        return context;
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        StringBuffer sb = new StringBuffer();
        sb.append(" CREATE TABLE IF NOT EXISTS ".concat(table_name).concat(" ( "));
        sb.append(" KEY TEXT PRIMARY KEY, ");
        sb.append(" VALUE TEXT ) ");
        db.execSQL(sb.toString());

        sb = new StringBuffer();
        sb.append(" CREATE TABLE IF NOT EXISTS ".concat(slotitem_table_name).concat(" ( "));
        sb.append(" KEY INTEGER PRIMARY KEY, ");
        sb.append(" KCID INTEGER, ");
        sb.append(" VALUE TEXT ) ");
        db.execSQL(sb.toString());
        Log.e("KCA", "table generated");

        sb = new StringBuffer();
        sb.append(" CREATE TABLE IF NOT EXISTS ".concat(questlist_table_name).concat(" ( "));
        sb.append(" KEY INTEGER PRIMARY KEY, ");
        sb.append(" VALUE TEXT, ");
        sb.append(" TYPE TEXT, ");
        sb.append(" TIME TEXT ) "); // YY-MM-DD-HH
        db.execSQL(sb.toString());
        Log.e("KCA", "table generated");

        sb = new StringBuffer();
        sb.append(" CREATE TABLE IF NOT EXISTS ".concat(error_table_name).concat(" ( "));
        sb.append(" type TEXT, ");
        sb.append(" version TEXT, ");
        sb.append(" url TEXT, ");
        sb.append(" request TEXT, ");
        sb.append(" data TEXT, ");
        sb.append(" error TEXT, ");
        sb.append(" timestamp TIMESTAMP DEFAULT CURRENT_TIMESTAMP NOT NULL ) "); // YY-MM-DD-HH
        db.execSQL(sb.toString());

        sb = new StringBuffer();
        sb.append(" CREATE TABLE IF NOT EXISTS ".concat(resver_table_name).concat(" ( "));
        sb.append(" file TEXT, ");
        sb.append(" version INTEGER ) ");
        db.execSQL(sb.toString());
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        if (oldVersion < 4) {
            if (oldVersion < 3) {
                db.execSQL("drop table if exists " + table_name);
                db.execSQL("drop table if exists " + error_table_name);
                db.execSQL("drop table if exists " + slotitem_table_name);
            }
            db.execSQL("drop table if exists " + questlist_table_name);
        }
        onCreate(db);
    }

    public int getResVer(String filename) {
        int value = -1;
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.query(resver_table_name, null, "file=?", new String[]{filename}, null, null, null);
        try {
            if (c != null && c.getCount() > 0) {
                c.moveToFirst();
                value = c.getInt(c.getColumnIndexOrThrow("version"));
            }
        } catch (Exception e) {
            recordErrorLog(ERROR_TYPE_DB, "getResVer", filename, "", getStringFromException(e));
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return value;
    }

    public int getTotalResVer() {
        int value = 0;
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.query(resver_table_name, null, null, null, null, null, null);
        try {
            while (c.moveToNext()) {
                String name =c.getString(c.getColumnIndexOrThrow("file"));
                value = Math.max(value, c.getInt(c.getColumnIndexOrThrow("version")));
            }
        } catch (Exception e) {
            // do nothing
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return value;
    }

    public void putResVer(String filename, long version) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("file", filename);
        values.put("version", version);
        int u = db.update(resver_table_name, values, "file=?", new String[]{filename});
        if (u == 0) {
            db.insertWithOnConflict(resver_table_name, null, values, SQLiteDatabase.CONFLICT_REPLACE);
        }
    }

    public void clearResVer() {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(resver_table_name, null, null);
    }

    public void clearQuest() {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(questlist_table_name, null, null);
    }

    public void recordErrorLog(String type, String url, String request, String data, String error) {
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("type", type);
        values.put("version", BuildConfig.VERSION_NAME);
        values.put("url", url);
        values.put("request", request);
        values.put("data", data);
        values.put("error", error);
        db.insert(error_table_name, null, values);
    }

    public List<String> getErrorLog(int limit, boolean full) {
        List<String> log_list = new ArrayList<>();
        SQLiteDatabase db = this.getReadableDatabase();
        String col, sql;
        String type, version, url, request, data, error, timestamp;
        if (full)
            col = "type, version, url, request, data, error, datetime(timestamp, 'localtime') AS ts";
        else col = "type, version, url, error";

        if (limit > 0)
            sql = KcaUtils.format("SELECT %s FROM %s ORDER BY timestamp DESC LIMIT %d", col, error_table_name, limit);
        else
            sql = KcaUtils.format("SELECT %s FROM %s ORDER BY timestamp DESC", col, error_table_name);

        Cursor c = db.rawQuery(sql, null);
        while (c.moveToNext()) {
            type = c.getString(c.getColumnIndexOrThrow("type"));
            url = c.getString(c.getColumnIndexOrThrow("url"));
            error = c.getString(c.getColumnIndexOrThrow("error"));
            version = c.getString(c.getColumnIndexOrThrow("version"));
            if (full) {
                request = c.getString(c.getColumnIndexOrThrow("request"));
                data = c.getString(c.getColumnIndexOrThrow("data"));
                timestamp = c.getString(c.getColumnIndexOrThrow("ts"));
                log_list.add(KcaUtils.format("[%s]\t%s\t%s\t%s\t%s\t%s\t%s", type, version, url, error, request, data, timestamp));
            } else {
                String recent_indicate = version.equals(BuildConfig.VERSION_NAME) ? "*" : "";
                log_list.add(KcaUtils.format("[%s%s]\t%s\t%s", type, recent_indicate, url, error));
            }
        }
        c.close();
        return log_list;
    }

    /**
     * Recent sniffer errors for the diagnostics log: time, version, API path and error only,
     * through the log filter. Resource URL rows hold text from other apps, so they are left out.
     */
    public List<String> getSnifferErrorRows(int limit) {
        List<String> rows = new ArrayList<>();
        KcaSnifferLog log = KcaSnifferLog.get();
        SQLiteDatabase db = this.getReadableDatabase();
        try (Cursor c = db.rawQuery(KcaUtils.format(
                "SELECT version, url, error, datetime(timestamp, 'localtime') AS ts FROM %s"
                        + " WHERE type = ? AND url != ? ORDER BY timestamp DESC LIMIT %d", error_table_name, limit),
                new String[]{ERROR_TYPE_VPN, KCA_API_RESOURCE_URL})) {
            while (c.moveToNext()) {
                rows.add(c.getString(3) + "\t" + c.getString(0) + "\t"
                        + log.sanitize(c.getString(1)) + "\t" + log.sanitize(c.getString(2)));
            }
        }
        return rows;
    }

    public void clearErrorLog() {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(error_table_name, null, null);
    }

    // for kca_userdata
    public String getValue(String key) {
        // a value not written yet is the latest one
        KcaWriteQueue.Pending pending = writeQueue.get(key);
        if (pending != null) return pending.value;

        String value = null;
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.query(table_name, null, "KEY=?", new String[]{key}, null, null, null, null);
        try {
            if (c != null && c.getCount() > 0) {
                c.moveToFirst();
                value = c.getString(c.getColumnIndexOrThrow("VALUE"));
            }
        } catch (Exception e) {
            recordErrorLog(ERROR_TYPE_DB, "getValue", key, "", getStringFromException(e));
        } finally {
            if (c != null) {
                c.close();
            }
        }
        return value;
    }

    public void deleteValue(String key) {
        if (WRITE_BEHIND_KEYS.contains(key)) {
            writeQueue.schedule(key, null, this::writeInBackground);
            return;
        }
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(table_name, "KEY=?", new String[]{key});
    }

    public int getLength(String key) {
        String value = getValue(key);
        if (value == null) return -1;
        else return value.length();
    }

    public JsonObject getJsonObjectValue(String key) {
        String value = getValue(key);
        if (value == null) return null;
        else {
            try {
                JsonReader reader = new JsonReader(new StringReader(value));
                reader.setLenient(true);
                return new Gson().fromJson(reader, JsonObject.class);
            } catch (Exception e) {
                return null;
            }
        }
    }

    public JsonArray getJsonArrayValue(String key) {
        String value = getValue(key);
        if (value == null) return null;
        try {
            JsonReader reader = new JsonReader(new StringReader(value));
            reader.setLenient(true);
            return new Gson().fromJson(reader, JsonArray.class);
        } catch (Exception e) {
            Log.e("KCA-DB", getStringFromException(e));
            return null;
        }
    }

    public void putValue(String key, String value) {
        if (WRITE_BEHIND_KEYS.contains(key)) {
            writeQueue.schedule(key, value, this::writeInBackground);
        } else {
            writeValue(key, value);
        }
    }

    // runs on the write queue: a failure is recorded instead of crashing the app
    private void writeInBackground(String key, String value) {
        try {
            if (value != null) {
                writeValue(key, value);
            } else {
                getWritableDatabase().delete(table_name, "KEY=?", new String[]{key});
            }
        } catch (RuntimeException e) {
            Log.w("KCA-DB", "write " + key + ": " + e);
            try {
                recordErrorLog(ERROR_TYPE_DB, "putValue", key, "", getStringFromException(e));
            } catch (RuntimeException ignored) {
                // the DB cannot be written at all
            }
        }
    }

    private void writeValue(String key, String value) {
        long startNanos = System.nanoTime();
        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("KEY", key);
        values.put("VALUE", value);
        int u = db.update(table_name, values, "KEY=?", new String[]{key});
        if (u == 0) {
            db.insertWithOnConflict(table_name, null, values, SQLiteDatabase.CONFLICT_REPLACE);
        }
        addMainThreadWriteTime(startNanos);
    }

    public int getShipCount() {
        JsonArray data = getJsonArrayValue(DB_KEY_SHIPIFNO);
        if (data != null) return data.size();
        else return 0;
    }

    // for kca_slotitem
    public int getItemCount() {
        int result = 0;
        SQLiteDatabase db = this.getReadableDatabase();
        String query = KcaUtils.format("SELECT KEY from %s WHERE KCID NOT IN (%s)",
                slotitem_table_name, getNoCountItemDataString());
        Cursor c = db.rawQuery(query, null);
        result = c.getCount();
        c.close();
        return result;
    }

    public int getItemCountByKcId(int id) {
        int result = 0;
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT KEY from ".concat(slotitem_table_name).concat(" WHERE KCID=".concat(String.valueOf(id))), null);
        result = c.getCount();
        c.close();
        return result;
    }

    public HashSet<Integer> getItemKeyList() {
        HashSet<Integer> set = new HashSet<>();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.query(slotitem_table_name, null, null, null, null, null, null);
        while (c.moveToNext()) {
            set.add(c.getInt(c.getColumnIndexOrThrow("KEY")));
        }
        c.close();
        return set;
    }

    public JsonArray getItemData() {
        JsonArray data = new JsonArray();
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.rawQuery("SELECT KEY, KCID, VALUE from ".concat(slotitem_table_name), null);
        while (c.moveToNext()) {
            JsonObject row = new JsonObject();
            row.addProperty("key", c.getInt(c.getColumnIndexOrThrow("KEY")));
            row.addProperty("equip_id", c.getInt(c.getColumnIndexOrThrow("KCID")));
            row.addProperty("value", c.getString(c.getColumnIndexOrThrow("VALUE")));
            data.add(row);
        }
        c.close();
        return data;
    }

    public String getItemValue(int key) {
        String value = null;
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.query(slotitem_table_name, null, "KEY=?", new String[]{String.valueOf(key)}, null, null, null, null);
        if (c.getCount() > 0) {
            c.moveToFirst();
            value = c.getString(c.getColumnIndexOrThrow("VALUE"));
        }
        c.close();
        return value;
    }

    public void putItemValue(int key, String value) {
        SQLiteDatabase db = this.getWritableDatabase();
        JsonObject obj = JsonParser.parseString(value).getAsJsonObject();
        int slotitem_id = obj.get("api_slotitem_id").getAsInt();
        ContentValues values = new ContentValues();
        values.put("KEY", key);
        values.put("KCID", slotitem_id);
        values.put("VALUE", value);
        int u = db.update(slotitem_table_name, values, "KEY=?", new String[]{String.valueOf(key)});
        if (u == 0) {
            db.insertWithOnConflict(slotitem_table_name, null, values, SQLiteDatabase.CONFLICT_REPLACE);
        }
    }

    public void putBulkItemValue(JsonArray api_data) {
        long startNanos = System.nanoTime();
        SQLiteDatabase db = null;
        SQLiteStatement statement;
        try {
            if (api_data.size() > 0) {
                db = getWritableDatabase();
                db.beginTransaction();
                db.delete(slotitem_table_name, null, null);
                statement = db.compileStatement("INSERT INTO ".concat(slotitem_table_name).concat(" (KEY, KCID, VALUE) values (?, ?, ?)"));

                for (JsonElement item: api_data) {
                    int column = 1;
                    JsonObject item_data = item.getAsJsonObject();
                    String api_id = item_data.get("api_id").getAsString();
                    String api_slotitem_id = item_data.get("api_slotitem_id").getAsString();
                    statement.bindString(column++, api_id);
                    statement.bindString(column++, api_slotitem_id);
                    statement.bindString(column++, KcaJson.toJson(item_data));
                    statement.execute();
                }
                statement.close();
                db.setTransactionSuccessful();
            }
        } catch (RuntimeException e) {
            e.printStackTrace();
        } finally {
            if (db != null) {
                db.endTransaction();
            }
            addMainThreadWriteTime(startNanos);
        }
    }

    public void removeItemValue(String[] keys) {
        SQLiteDatabase db = this.getWritableDatabase();
        String condition = "";
        for (int i = 0; i < keys.length; i++) {
            condition = condition.concat("KEY=").concat(keys[i]);
            if (i != keys.length - 1) {
                condition = condition.concat(" OR ");
            }
        }
        int result = db.delete(slotitem_table_name, condition, null);
        Log.e("KCA", condition + " " + String.valueOf(result));
    }

    public JsonArray getCurrentQuestList() {
        Date currentTime = getJapanCalendarInstance().getTime();
        SimpleDateFormat df = getJapanSimpleDataFormat("yy-MM-dd-HH");
        String[] current_time = df.format(currentTime).split("-");

        SQLiteDatabase db = this.getReadableDatabase();
        JsonArray data = new JsonArray();
        Cursor c = db.rawQuery("SELECT KEY, VALUE FROM ".concat(questlist_table_name), null);
        Log.e("KCA", "getCurrentQuestList: " + String.valueOf(c.getCount()));
        while (c.moveToNext()) {
            boolean valid_flag = true;
            int quest_id = c.getInt(c.getColumnIndexOrThrow("KEY"));
            String quest_str = c.getString(c.getColumnIndexOrThrow("VALUE"));

            if (quest_str != null) {
                JsonObject quest_data = JsonParser.parseString(quest_str).getAsJsonObject();
                int quest_type = quest_data.get("api_type").getAsInt();

                String[] quest_time = getQuestDate(quest_id).split("-");
                if (current_time.length != 4) continue;
                boolean reset_passed = Integer.parseInt(current_time[3]) >= 5;
                switch (quest_type) {
                    case 1: // Daily
                        if (!quest_time[1].equals(current_time[1]) || !quest_time[2].equals(current_time[2])) {
                            valid_flag = false;
                        }
                        break;
                    case 2: // Weekly
                        SimpleDateFormat dateFormat = getJapanSimpleDataFormat("yy MM dd HH");
                        try {
                            JsonObject week_data = KcaUtils.getCurrentWeekData();
                            long start_time = week_data.get("start").getAsLong();
                            long end_time = week_data.get("end").getAsLong();
                            Date date1 = dateFormat.parse(KcaUtils.format("%s %s %s %s", quest_time[0], quest_time[1], quest_time[2], quest_time[3]));
                            long quest_timestamp = date1.getTime();
                            if (quest_timestamp < start_time || quest_timestamp >= end_time) {
                                valid_flag = false;
                            }
                        } catch (ParseException e) {
                            e.printStackTrace();
                        }
                        break;
                    case 3: // Monthly
                        if (!quest_time[1].equals(current_time[1]) && reset_passed) {
                            valid_flag = false;
                        }
                        break;
                    case 5: // Quarterly, Else
                        if (quest_id == 822 || quest_id == 854 || quest_id == 637 || quest_id == 643) { // Bq1, Bq2, F35, F39 (Quarterly)
                            int quest_month = Integer.parseInt(quest_time[1]);
                            int quest_quarter = quest_month - quest_month % 3;
                            int current_month = Integer.parseInt(current_time[1]);
                            int current_quarter = current_month - current_month % 3;
                            if (quest_quarter != current_quarter && reset_passed) {
                                valid_flag = false;
                            }
                        } else if (!quest_time[1].equals(current_time[1]) || !quest_time[2].equals(current_time[2])) {
                            valid_flag = false;
                        }
                        break;
                    default:
                        break;
                }
            }
            Log.e("KCA", KcaUtils.format("%d: %b", quest_id, valid_flag));
            if (valid_flag) {
                data.add(JsonParser.parseString(quest_str).getAsJsonObject());
            } else {
                db.delete(questlist_table_name, "KEY=?", new String[]{String.valueOf(quest_id)});
            }
        }
        c.close();
        return data;
    }

    // for kca_questlist
    public void checkValidQuest(JsonArray api_list, int type) {
        Date currentTime = getJapanCalendarInstance().getTime();
        SimpleDateFormat df = getJapanSimpleDataFormat("yy-MM-dd-HH");
        String[] current_time = df.format(currentTime).split("-");
        int last_no = -1;

        List<Integer> questIdList = new ArrayList<>();
        SQLiteDatabase db = this.getWritableDatabase();
        if (api_list == null) {
            db.delete(slotitem_table_name, "", null);
        } else {
            for (int i = 0; i < api_list.size(); i++) {
                int index = i + 1;
                JsonElement api_list_item = api_list.get(i);
                if (api_list_item.isJsonObject()) {
                    JsonObject item = api_list_item.getAsJsonObject();
                    int api_no = item.get("api_no").getAsInt();
                    questIdList.add(api_no);
                    last_no = api_no;
                }
            }

            String type_cond = "";
            if (type != -1 && type % 9 != 0) type_cond = " AND TYPE = ".concat(String.valueOf(type));
            if (questIdList.size() > 0) {
                // remove invalid quest
                db.delete(questlist_table_name, "KEY < ?".concat(type_cond), new String[]{String.valueOf(questIdList.get(0))});
                qt.deleteQuestTrackWithRange(-1, questIdList.get(0), type_cond);
                Log.e("KCA", KcaUtils.format("delete KEV < %d", questIdList.get(0)));

                for (int i = 0; i < questIdList.size() - 1; i++) {
                    db.delete(questlist_table_name, "KEY > ? AND KEY < ?".concat(type_cond),
                            new String[]{String.valueOf(questIdList.get(i)), String.valueOf(questIdList.get(i + 1))});
                    qt.deleteQuestTrackWithRange(questIdList.get(i), questIdList.get(i + 1), type_cond);
                    Log.e("KCA", KcaUtils.format("delete KEV > %d AND KEY < %d".concat(type_cond), questIdList.get(i), questIdList.get(i + 1)));
                }

                db.delete(questlist_table_name, "KEY > ?".concat(type_cond), new String[]{String.valueOf(last_no)});
                qt.deleteQuestTrackWithRange(last_no, -1, type_cond);
                Log.e("KCA", KcaUtils.format("delete KEV > %d".concat(type_cond), last_no));
            }

            if (questIdList.contains(212) && questIdList.contains(218)) {
                qt.setApDupFlag();
            }

            for (int i = 0; i < api_list.size(); i++) {
                JsonElement api_list_item = api_list.get(i);
                if (api_list_item.isJsonObject()) {
                    JsonObject item = api_list_item.getAsJsonObject();
                    int api_no = item.get("api_no").getAsInt();
                    int api_state = item.get("api_state").getAsInt();
                    int api_type = item.get("api_type").getAsInt();
                    if (api_state == 2 || api_state == 3) {
                        putQuest(api_no, item.toString(), api_type);
                    } else {
                        removeQuest(api_no);
                    }
                }
            }
        }
        test3();
    }

    public String getQuest(int key) {
        String value = null;
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.query(questlist_table_name, null, "KEY=?", new String[]{String.valueOf(key)}, null, null, null, null);
        if (c.moveToFirst()) {
            value = c.getString(c.getColumnIndexOrThrow("VALUE"));
        }
        c.close();
        return value;
    }

    public String getQuestDate(int key) {
        String value = null;
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.query(questlist_table_name, null, "KEY=?", new String[]{String.valueOf(key)}, null, null, null, null);
        if (c.getCount() > 0) {
            c.moveToFirst();
            value = c.getString(c.getColumnIndexOrThrow("TIME"));
        }
        c.close();
        return value;
    }

    public void putQuest(int key, String value, int type) {
        Date currentTime = getJapanCalendarInstance().getTime();
        SimpleDateFormat df = getJapanSimpleDataFormat("yy-MM-dd-HH");
        String time = df.format(currentTime);

        SQLiteDatabase db = this.getWritableDatabase();
        ContentValues values = new ContentValues();
        values.put("KEY", key);
        values.put("VALUE", value);
        values.put("TYPE", type);
        values.put("TIME", time);

        int u = db.update(questlist_table_name, values, "KEY=?", new String[]{String.valueOf(key)});
        if (u == 0) {
            db.insertWithOnConflict(questlist_table_name, null, values, SQLiteDatabase.CONFLICT_REPLACE);
        }
        qt.addQuestTrack(key);
    }

    public void removeQuest(int key) {
        SQLiteDatabase db = this.getWritableDatabase();
        db.delete(questlist_table_name, "KEY=?", new String[]{String.valueOf(key)});
        qt.removeQuestTrack(key, false);
    }

    public String getCurrentQuestCode() {
        List<String> all_code = new ArrayList<>();
        JsonArray api_list = getCurrentQuestList();
        for (int i = 0; i < api_list.size(); i++) {
            JsonObject api_list_item = api_list.get(i).getAsJsonObject();
            String api_no = api_list_item.get("api_no").getAsString();
        }
        JsonArray tracked_quest = qt.getQuestTrackerData();
        for (int i = 0; i < tracked_quest.size(); i++) {
            JsonObject item = tracked_quest.get(i).getAsJsonObject();
            String id = item.get("id").getAsString();
            boolean active = item.get("active").getAsBoolean();
            JsonArray cond = item.getAsJsonArray("cond");
        }
        return KcaUtils.joinStr(all_code, "");
    }

    public void initExpScore() {
        Date currentTime = getJapanCalendarInstance().getTime();
        SimpleDateFormat df = getJapanSimpleDataFormat("yy-MM-dd-HH");
        String time = df.format(currentTime);

        String prevTime = getValue(DB_KEY_EXPTIME);
        if (prevTime == null) {
            putValue(DB_KEY_EXPTIME, time);
            putValue(DB_KEY_EXPCRNT, "0");
            putValue(DB_KEY_EXPTDAY, "0");
        }
    }

    public float[] getExpScore() {
        float[] exp = new float[2];
        String expCurrentText = getValue(DB_KEY_EXPCRNT);
        String expTodayText = getValue(DB_KEY_EXPTDAY);
        int currentExp = expCurrentText != null ? Integer.parseInt(expCurrentText) : 0;
        int todayExp = expTodayText != null ? Integer.parseInt(expTodayText) : 0;
        exp[0] = currentExp * 7.0f / 10000;
        exp[1] = todayExp * 7.0f / 10000;
        return exp;
    }

    public void updateExpScore(int exp) {
        updateExpScore(exp, false);
    }

    public void updateExpScore(int exp, boolean only_total) {
        Date currentTime = getJapanCalendarInstance().getTime();
        SimpleDateFormat df = getJapanSimpleDataFormat("yy-MM-dd-HH");
        String time = df.format(currentTime);

        String prevTime = getValue(DB_KEY_EXPTIME);
        if (prevTime == null) {
            putValue(DB_KEY_EXPTIME, time);
            putValue(DB_KEY_EXPCRNT, String.valueOf(exp));
            putValue(DB_KEY_EXPTDAY, String.valueOf(exp));
        } else {
            int prevCrnt = Integer.parseInt(getValue(DB_KEY_EXPCRNT));
            int prevTday = Integer.parseInt(getValue(DB_KEY_EXPTDAY));
            String[] pt = prevTime.split("-");
            String[] ct = time.split("-");

            long datediff = 0;
            try {
                Date date1 = df.parse(prevTime);
                Date date2 = df.parse(time);
                long diff = date2.getTime() - date1.getTime();
                datediff = TimeUnit.DAYS.convert(diff, TimeUnit.MILLISECONDS);
            } catch (ParseException e) {
                e.printStackTrace();
            }

            boolean isReset = datediff >= 1;
            boolean isSameDate = pt[1].equals(ct[1]) && pt[2].equals(ct[2]);
            boolean is2amPassed = (isSameDate && Integer.parseInt(pt[3]) < 2 && Integer.parseInt(ct[3]) >= 2)
                    || (!isSameDate && Integer.parseInt(pt[3]) >= 2 && Integer.parseInt(ct[3]) >= 2);
            boolean is2pmPassed = (isSameDate && Integer.parseInt(pt[3]) < 14 && Integer.parseInt(ct[3]) >= 14);

            if (is2pmPassed) prevCrnt = 0;
            if (isReset || is2amPassed) {
                prevTday = 0;
                prevCrnt = 0;
            }

            putValue(DB_KEY_EXPCRNT, String.valueOf(only_total ? prevCrnt : prevCrnt + exp));
            putValue(DB_KEY_EXPTDAY, String.valueOf(prevTday + exp));
            putValue(DB_KEY_EXPTIME, time);
        }
    }

    public String getQuestListData() {
        SQLiteDatabase db = this.getReadableDatabase();
        StringBuilder sb = new StringBuilder();
        Cursor c = db.query(questlist_table_name, null, null, null, null, null, null);
        while (c.moveToNext()) {
            String key = c.getString(c.getColumnIndexOrThrow("KEY"));
            String value = c.getString(c.getColumnIndexOrThrow("VALUE"));
            String time = c.getString(c.getColumnIndexOrThrow("TIME"));
            sb.append(KcaUtils.format("[%s] %s %s\n", key, value, time));
        }
        c.close();
        return sb.toString().trim();
    }

    public String getNoCountItemDataString() {
        List<String> strList = new ArrayList<>();
        for (int item: KcaApiData.kcNotCountItemData) {
            strList.add(KcaUtils.format("%s", item));
        }
        return KcaUtils.joinStr(strList,",");
    }

    // test code
    public void test() {
        SQLiteDatabase db = this.getReadableDatabase();
        Cursor c = db.query(table_name, null, null, null, null, null, null);
        while (c.moveToNext()) {
            String key = c.getString(c.getColumnIndexOrThrow("KEY"));
            String value = c.getString(c.getColumnIndexOrThrow("VALUE"));
            Log.e("KCA", KcaUtils.format("%s -> %s (%d)", key, value.substring(0, Math.min(50, value.length())), value.length()));
        }
        /*
        c = db.query(slotitem_table_name, null, null, null, null, null, null);
        while(c.moveToNext()) {
            String key = c.getString(c.getColumnIndexOrThrow("KEY"));
            String value = c.getString(c.getColumnIndexOrThrow("VALUE"));
            Log.e("KCA", KcaUtils.format("%s -> %s (%d)", key, value.substring(0, Math.min(50, value.length())), value.length()));
        }
        */
        c.close();
    }

    public void test2() {
        SQLiteDatabase db = this.getReadableDatabase();
        int count = 0;
        Cursor c = db.query(slotitem_table_name, null, null, null, null, null, null);
        while (c.moveToNext()) {
            String key = c.getString(c.getColumnIndexOrThrow("KEY"));
            String value = c.getString(c.getColumnIndexOrThrow("VALUE"));
            Log.e("KCA", KcaUtils.format("%s -> %s (%d)", key, value.substring(0, Math.min(50, value.length())), value.length()));
            count += 1;
        }
        Log.e("KCA", "Total: " + String.valueOf(count));
        c.close();
    }

    public void test3() {
        SQLiteDatabase db = this.getReadableDatabase();
        int count = 0;
        Cursor c = db.query(questlist_table_name, null, null, null, null, null, null);
        while (c.moveToNext()) {
            String key = c.getString(c.getColumnIndexOrThrow("KEY"));
            String value = c.getString(c.getColumnIndexOrThrow("VALUE"));
            String time = c.getString(c.getColumnIndexOrThrow("TIME"));
            Log.e("KCA", KcaUtils.format("%s\t%s\t%s", key, value.substring(0, Math.min(50, value.length())), time));
            count += 1;
        }
        Log.e("KCA", "Total: " + String.valueOf(count));
        c.close();
    }
}
