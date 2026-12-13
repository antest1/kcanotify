package com.antest1.kcanotify;

import android.util.Log;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.net.URLDecoder;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

// Sends quest, Akashi improvement and event reward data to kcrdb (https://kcrdb.hitomaru.dev/docs)
public class KcaKcrdbAPI {
    public static final String BASE_URL = "https://kcrdb.hitomaru.dev";
    public static final String X_ORIGIN = "com.antest1.kcanotify";
    public static final String X_VERSION = BuildConfig.VERSION_NAME;
    public static final String USER_AGENT = KcaUtils.format("Kcanotify/%s", BuildConfig.VERSION_NAME);

    public static final String REQ_QUESTS = "/quests";
    public static final String REQ_QUEST_ITEMS = "/quest-items";
    public static final String REQ_REMODEL_SLOTLIST = "/remodel_slotlist";
    public static final String REQ_REMODEL_SLOTLIST_DETAIL = "/remodel_slotlist_detail";
    public static final String REQ_REMODEL_SLOT = "/remodel_slot";
    public static final String REQ_REMODEL_SLOT_RECOVER = "/remodel_slot_recover";
    public static final String REQ_EVENT_REWARDS = "/event-rewards";

    // recipes every arsenal lists, whatever the ships and the day
    static final List<Integer> DEFAULT_RECIPES = Arrays.asList(101, 201, 301, 306);

    private static final String SELECT_NO_KEY = "api_select_no";
    private static final MediaType MEDIA_TYPE = MediaType.parse("application/json");
    private static final TimeZone JST = TimeZone.getTimeZone("Asia/Tokyo");

    private final OkHttpClient client = new OkHttpClient.Builder()
            .callTimeout(10, TimeUnit.SECONDS)
            .build();
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            1, 1, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>());

    // GotoBrowser data with WebView DevTools on; its responses may have been changed
    private boolean isDevRequestFlag = false;
    // the server time of the response being handled, or when it was received
    private long responseTime = -1;

    // the quest list last seen, to skip sending the same list again
    private String lastQuestList = null;
    private final Set<Integer> lastQuestIds = new HashSet<>();

    public KcaKcrdbAPI() {
        executor.allowCoreThreadTimeOut(true);
    }

    public void setDevFlag(boolean dev_flag) {
        isDevRequestFlag = dev_flag;
    }

    public void setResponseTime(long time) {
        responseTime = time;
    }

    public void sendQuestList(int tabId, JsonArray apiList) {
        JsonArray list = filterQuestList(apiList);
        if (list.size() == 0 || !hasQuestListChange(tabId, list)) return;
        JsonObject body = new JsonObject();
        body.add("list", list);
        post(REQ_QUESTS, body);
    }

    public void sendQuestItem(String request, JsonObject apiData) {
        post(REQ_QUEST_ITEMS, buildQuestItem(request, apiData));
    }

    public void sendRemodelSlotlist(int flagShipId, int helperShipId, JsonArray apiData) {
        post(REQ_REMODEL_SLOTLIST, buildRemodelSlotlist(flagShipId, helperShipId, getJstDay(), apiData));
    }

    public void sendRemodelSlotlistDetail(int flagShipId, int helperShipId, int apiId,
                                          int slotMasterId, int slotLevel, JsonObject apiData) {
        post(REQ_REMODEL_SLOTLIST_DETAIL, buildRemodelSlotlistDetail(flagShipId, helperShipId, getJstDay(),
                apiId, slotMasterId, slotLevel, apiData));
    }

    public void sendRemodelSlot(int flagShipId, int helperShipId, int apiId, int certainFlag, JsonObject apiData) {
        post(REQ_REMODEL_SLOT, buildRemodelSlot(flagShipId, helperShipId, getJstDay(),
                apiId, certainFlag, apiData));
    }

    public void sendRemodelSlotRecover(int flagShipId, int helperShipId, int apiId, int slotMasterId,
                                       int slotLevel, int devNum, JsonObject apiData) {
        post(REQ_REMODEL_SLOT_RECOVER, buildRemodelSlotRecover(flagShipId, helperShipId, getJstDay(),
                apiId, slotMasterId, slotLevel, devNum, apiData));
    }

    public void sendEventReward(int world, int map, int difficulty, JsonObject battleResult) {
        post(REQ_EVENT_REWARDS, buildEventReward(world, map, difficulty, battleResult));
    }

    // Quest list: the whole tab (0) is sent when it changed, other tabs when they show a new quest
    synchronized boolean hasQuestListChange(int tabId, JsonArray list) {
        Set<Integer> ids = new HashSet<>();
        for (JsonElement quest : list) {
            JsonObject obj = quest.getAsJsonObject();
            if (obj.has("api_no")) ids.add(obj.get("api_no").getAsInt());
        }
        if (tabId == 0) {
            String current = list.toString();
            boolean changed = !current.equals(lastQuestList);
            lastQuestList = current;
            lastQuestIds.clear();
            lastQuestIds.addAll(ids);
            return changed;
        } else {
            ids.removeAll(lastQuestIds);
            lastQuestIds.addAll(ids);
            return !ids.isEmpty();
        }
    }

    // Old quest lists pad empty slots with -1
    static JsonArray filterQuestList(JsonArray apiList) {
        JsonArray list = new JsonArray();
        if (apiList == null) return list;
        for (JsonElement quest : apiList) {
            if (quest != null && quest.isJsonObject()) list.add(quest);
        }
        return list;
    }

    static JsonObject buildQuestItem(String request, JsonObject apiData) {
        if (apiData == null) return null;
        int questId = 0;
        // api_select_no, api_select_no2, ... in that order
        TreeMap<Integer, Integer> selectNo = new TreeMap<>();
        for (String param : request.split("&")) {
            String[] kv = param.split("=", 2);
            if (kv.length < 2) continue;
            try {
                String key = URLDecoder.decode(kv[0], "UTF-8");
                int value = Integer.parseInt(URLDecoder.decode(kv[1], "UTF-8"));
                if (key.equals("api_quest_id")) {
                    questId = value;
                } else if (key.startsWith(SELECT_NO_KEY)) {
                    String suffix = key.substring(SELECT_NO_KEY.length());
                    selectNo.put(suffix.isEmpty() ? 0 : Integer.parseInt(suffix), value);
                }
            } catch (Exception e) {
                // not a number: not a field kcrdb takes
            }
        }
        if (questId <= 0) return null;

        JsonObject body = new JsonObject();
        body.addProperty("api_quest_id", questId);
        if (!selectNo.isEmpty()) {
            JsonArray selected = new JsonArray();
            for (Map.Entry<Integer, Integer> entry : selectNo.entrySet()) selected.add(entry.getValue());
            body.add("api_select_no", selected);
        }
        body.add("data", apiData);
        return body;
    }

    static JsonObject buildRemodelSlotlist(int flagShipId, int helperShipId, int day, JsonArray apiData) {
        if (flagShipId <= 0 || helperShipId <= 0 || apiData == null) return null;
        JsonObject body = remodelBase(flagShipId, helperShipId, day);
        body.add("data", apiData);
        return body;
    }

    static JsonObject buildRemodelSlotlistDetail(int flagShipId, int helperShipId, int day, int apiId,
                                                 int slotMasterId, int slotLevel, JsonObject apiData) {
        if (flagShipId <= 0 || helperShipId <= 0 || slotMasterId <= 0 || apiData == null) return null;
        if (DEFAULT_RECIPES.contains(apiId)) return null;
        JsonObject body = remodelBase(flagShipId, helperShipId, day);
        body.addProperty("api_id", apiId);
        body.addProperty("api_slot_id", slotMasterId);
        body.addProperty("api_slot_level", slotLevel);
        body.add("data", apiData);
        return body;
    }

    // Sent only when the improvement succeeded, without the player's item IDs and resources
    static JsonObject buildRemodelSlot(int flagShipId, int helperShipId, int day, int apiId,
                                       int certainFlag, JsonObject apiData) {
        if (flagShipId <= 0 || helperShipId <= 0 || apiData == null) return null;
        if (DEFAULT_RECIPES.contains(apiId)) return null;
        if (!apiData.has("api_remodel_flag") || apiData.get("api_remodel_flag").getAsInt() != 1) return null;
        if (!apiData.has("api_remodel_id") || !apiData.has("api_after_slot")) return null;

        JsonObject data = apiData.deepCopy();
        data.remove("api_after_material");
        JsonArray remodelId = data.getAsJsonArray("api_remodel_id");
        JsonObject afterSlot = data.getAsJsonObject("api_after_slot");
        if (remodelId.size() < 2 || !afterSlot.has("api_level")) return null;
        int idBefore = remodelId.get(0).getAsInt();
        int idAfter = remodelId.get(1).getAsInt();
        // the level before: an item that turned into another one was at 10
        int levelBefore = idBefore != idAfter ? 10 : afterSlot.get("api_level").getAsInt() - 1;
        afterSlot.remove("api_id");
        afterSlot.remove("api_locked");
        afterSlot.remove("api_alv");
        JsonElement useSlotId = data.remove("api_use_slot_id");
        if (useSlotId != null && useSlotId.isJsonArray()) {
            data.addProperty("api_use_slot_num", useSlotId.getAsJsonArray().size());
        }

        JsonObject body = remodelBase(flagShipId, helperShipId, day);
        body.addProperty("api_id", apiId);
        body.addProperty("api_slot_id", idBefore);
        body.addProperty("api_slot_level", levelBefore);
        body.addProperty("api_certain_flag", certainFlag);
        body.add("data", data);
        return body;
    }

    // Star removal: sent for every recipe and without a helper ship, to see how often it works
    static JsonObject buildRemodelSlotRecover(int flagShipId, int helperShipId, int day, int apiId,
                                              int slotMasterId, int slotLevel, int devNum, JsonObject apiData) {
        if (flagShipId <= 0 || slotMasterId <= 0 || slotLevel <= 0 || apiData == null) return null;
        JsonObject body = remodelBase(flagShipId, Math.max(helperShipId, 0), day);
        body.addProperty("api_id", apiId);
        body.addProperty("api_slot_id", slotMasterId);
        body.addProperty("api_slot_level", slotLevel);
        body.addProperty("api_dev_num", devNum);
        body.addProperty("api_recover_flag",
                apiData.has("api_recover_flag") ? apiData.get("api_recover_flag").getAsInt() : 0);
        return body;
    }

    static JsonObject buildEventReward(int world, int map, int difficulty, JsonObject battleResult) {
        if (world <= 0 || map <= 0 || difficulty <= 0 || battleResult == null) return null;
        JsonElement eventItem = battleResult.get("api_get_eventitem");
        if (eventItem == null || !eventItem.isJsonArray()) return null;
        JsonObject body = new JsonObject();
        body.addProperty("world", world);
        body.addProperty("map", map);
        body.addProperty("difficulty", difficulty);
        body.add("api_get_eventitem", eventItem);
        JsonElement selectReward = battleResult.get("api_select_reward_dict");
        if (selectReward != null && selectReward.isJsonObject()) body.add("api_select_reward_dict", selectReward);
        return body;
    }

    private static JsonObject remodelBase(int flagShipId, int helperShipId, int day) {
        JsonObject body = new JsonObject();
        body.addProperty("flag_ship_id", flagShipId);
        body.addProperty("helper_ship_id", helperShipId);
        body.addProperty("day", day);
        return body;
    }

    // Akashi's list changes with the day of the week in Japan; Sunday is 0
    static int getJstDay(long timeMillis) {
        Calendar calendar = Calendar.getInstance(JST);
        calendar.setTimeInMillis(timeMillis);
        return calendar.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY;
    }

    // the server time when known, so a wrong device clock does not shift the day
    private int getJstDay() {
        return getJstDay(responseTime > 0 ? responseTime : System.currentTimeMillis());
    }

    private void post(String path, JsonObject body) {
        if (body == null || isDevRequestFlag) return;
        String content = body.toString();
        executor.execute(() -> {
            Request request = new Request.Builder()
                    .url(BASE_URL.concat(path))
                    .post(RequestBody.create(content, MEDIA_TYPE))
                    .addHeader("User-Agent", USER_AGENT)
                    .addHeader("x-origin", X_ORIGIN)
                    .addHeader("x-version", X_VERSION)
                    .build();
            try (Response response = client.newCall(request).execute()) {
                if (!response.isSuccessful()) {
                    Log.w("KCA", KcaUtils.format("kcrdb %s: %d", path, response.code()));
                }
            } catch (Exception e) {
                Log.w("KCA", KcaUtils.format("kcrdb %s: %s", path, e.getClass().getSimpleName()));
            }
        });
    }
}
