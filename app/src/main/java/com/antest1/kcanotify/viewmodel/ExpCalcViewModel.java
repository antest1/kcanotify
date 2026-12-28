package com.antest1.kcanotify.viewmodel;

import android.app.Application;
import android.util.SparseArray;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;

import com.antest1.kcanotify.KcaApiData;
import com.antest1.kcanotify.KcaConstants;
import com.antest1.kcanotify.KcaDBHelper;
import com.antest1.kcanotify.KcaUtils;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static com.antest1.kcanotify.KcaApiData.getShipTranslation;

/**
 * Business logic for {@link com.antest1.kcanotify.activity.ExpCalcActivity}.
 *
 * <p>Owns the experience/ship data, the EXP formulas and the saved levelling plans. It contains no
 * references to views so the same logic can be reused by the Compose UI.
 */
public class ExpCalcViewModel extends AndroidViewModel {
    public static final int LEVEL_MAX = 188;
    public static final int RANK_S = 0;
    public static final int RANK_A = 1;
    public static final int RANK_B = 2;
    public static final int RANK_C = 3;
    public static final int RANK_D = 4;

    private KcaDBHelper dbHelper;
    private JsonObject expShipData;
    private JsonObject expSortieData;
    private String[] sortieMap = new String[0];
    private List<JsonObject> shipItemList = new ArrayList<>();
    private String[] shipLabelList = new String[0];

    private final SparseArray<String> trackValues = new SparseArray<>();
    private int count;

    public ExpCalcViewModel(@NonNull Application application) {
        super(application);
    }

    /**
     * Loads (or reloads) the data used by the screen.
     *
     * @return false when the bundled experience data could not be read.
     */
    public boolean init() {
        dbHelper = new KcaDBHelper(getApplication(), null, KcaConstants.KCANOTIFY_DB_VERSION);
        KcaApiData.setDBHelper(dbHelper);
        KcaUtils.setDefaultGameData(getApplication(), dbHelper);

        int expLoadResult = KcaApiData.loadShipExpInfoFromAssets(getApplication().getAssets());
        int expSortieResult = KcaApiData.loadSortieExpInfoFromAssets(getApplication().getAssets());
        if (expLoadResult != 1 || expSortieResult != 1) {
            return false;
        }

        count = 0;
        trackValues.clear();

        expShipData = dbHelper.getJsonObjectValue(KcaConstants.DB_KEY_EXPSHIP);
        expSortieData = dbHelper.getJsonObjectValue(KcaConstants.DB_KEY_EXPSORTIE);
        if (expSortieData != null) {
            sortieMap = new String[expSortieData.size()];
            int m = 0;
            for (Map.Entry<String, JsonElement> data : expSortieData.entrySet()) {
                sortieMap[m] = data.getKey();
                m++;
            }
        } else {
            sortieMap = new String[0];
        }

        JsonArray shipData = dbHelper.getJsonArrayValue(KcaConstants.DB_KEY_SHIPIFNO);
        if (shipData == null) shipData = new JsonArray();
        Type listType = new TypeToken<List<JsonObject>>() {
        }.getType();
        shipItemList = new Gson().fromJson(shipData, listType);
        if (shipItemList == null) shipItemList = new ArrayList<>();
        Collections.sort(shipItemList, new StatComparator());

        shipLabelList = new String[shipItemList.size()];
        for (int i = 0; i < shipLabelList.length; i++) {
            int lv = shipItemList.get(i).get("api_lv").getAsInt();
            int shipId = shipItemList.get(i).get("api_ship_id").getAsInt();
            String name = "???";
            JsonObject kcShipData = KcaApiData.getKcShipDataById(shipId, "name");
            if (kcShipData != null) {
                name = getShipTranslation(kcShipData.get("name").getAsString(), shipId, false);
            }
            shipLabelList[i] = KcaUtils.format("[Lv.%d] %s", lv, name);
        }
        return true;
    }

    public String[] getSortieMap() {
        return sortieMap;
    }

    public List<JsonObject> getShipItemList() {
        return shipItemList;
    }

    public String[] getShipLabelList() {
        return shipLabelList;
    }

    public String[] getLevelList() {
        String[] levelList = new String[LEVEL_MAX];
        for (int i = 0; i < LEVEL_MAX; i++) {
            levelList[i] = String.valueOf(i + 1);
        }
        return levelList;
    }

    public static String[] getRankList() {
        return new String[]{"S", "A", "B", "C", "D"};
    }

    public int getShipLevel(JsonObject ship) {
        return ship.get("api_lv").getAsInt();
    }

    public int getShipExp(JsonObject ship) {
        return ship.getAsJsonArray("api_exp").get(0).getAsInt();
    }

    /**
     * @return the level at which the ship remodels, or 0 when it has no further remodel.
     */
    public int getAfterLv(JsonObject ship) {
        int shipId = ship.get("api_ship_id").getAsInt();
        JsonObject kcShipData = KcaApiData.getKcShipDataById(shipId, "afterlv");
        if (kcShipData != null && kcShipData.has("afterlv")) {
            return kcShipData.get("afterlv").getAsInt();
        }
        return 0;
    }

    /**
     * @return the cumulative EXP needed to reach the given 1-based level.
     */
    public int getLevelExp(int level) {
        if (expShipData == null) return 0;
        JsonArray expData = expShipData.getAsJsonArray(String.valueOf(level));
        if (expData == null) return 0;
        return expData.get(1).getAsInt();
    }

    /**
     * Applies the MVP / flagship / rank multipliers to the base experience.
     */
    public static int getMapExp(String baseText, boolean mvp, boolean flagship, int rank) {
        if (baseText == null) baseText = "";
        if (baseText.length() > 9) baseText = baseText.substring(0, 9);
        int mapexp = 1;
        if (!baseText.isEmpty()) mapexp = Integer.parseInt(baseText);
        if (mapexp == 0) mapexp = 1;

        if (mvp) mapexp *= 2;
        if (flagship) mapexp = (mapexp * 3) / 2;
        switch (rank) {
            case RANK_S:
                mapexp = mapexp * 6 / 5;
                break;
            case RANK_C:
                mapexp = mapexp * 8 / 10;
                break;
            case RANK_D:
                mapexp = mapexp * 7 / 10;
                break;
            default:
                break;
        }
        return mapexp;
    }

    /**
     * Computes the values shown on screen for the current inputs.
     */
    public static ScreenResult calcScreen(int currentExp, int targetExp, String baseText,
                                          boolean mvp, boolean flagship, int rank) {
        int mapexp = getMapExp(baseText, mvp, flagship, rank);
        int remainexp = Math.max(0, targetExp - currentExp);
        int leftCount = (int) Math.ceil((double) remainexp / mapexp);
        return new ScreenResult(mapexp, remainexp, leftCount);
    }

    /**
     * Copies the selected ship and adds the snapshot of the calculator inputs used by a saved plan.
     */
    public JsonObject createTrackData(JsonObject ship, int currentLv, int targetLv, String map,
                                      int rank, boolean flagship, boolean mvp,
                                      int currentExp, int targetExp, int counter,
                                      String baseText) {
        if (ship == null) return null;
        JsonObject data = KcaUtils.getJsonObjectCopy(ship);
        data.addProperty("current_lv", String.valueOf(currentLv));
        data.addProperty("target_lv", String.valueOf(targetLv));
        data.addProperty("map", map);
        String[] ranks = getRankList();
        String rankText = rank >= 0 && rank < ranks.length ? ranks[rank] : ranks[RANK_S];
        data.addProperty("rank", rankText);
        data.addProperty("is_flagship", flagship);
        data.addProperty("is_mvp", mvp);
        data.addProperty("current_exp", String.valueOf(currentExp));
        data.addProperty("target_exp", String.valueOf(targetExp));
        data.addProperty("counter", String.valueOf(counter));
        data.addProperty("mapexp", getMapExp(baseText, mvp, flagship, rank));
        return data;
    }

    /**
     * Builds the display model of one saved plan row.
     */
    public TrackRow buildTrackRow(int tag, JsonObject data) {
        int shipId = data.get("api_ship_id").getAsInt();
        String shipName = "???";
        JsonObject kcShipData = KcaApiData.getKcShipDataById(shipId, "name");
        if (kcShipData != null && kcShipData.has("name")) {
            shipName = getShipTranslation(kcShipData.get("name").getAsString(), shipId, false);
        }

        int currentExp = data.has("current_exp") ? data.get("current_exp").getAsInt() : 0;
        int targetExp = data.has("target_exp") ? data.get("target_exp").getAsInt() : 0;

        return new TrackRow(
                tag,
                shipName,
                data.has("current_lv") ? data.get("current_lv").getAsString() : "",
                data.has("target_lv") ? data.get("target_lv").getAsString() : "",
                String.valueOf(Math.max(0, targetExp - currentExp)),
                data.has("counter") ? data.get("counter").getAsString() : "",
                data.has("map") ? data.get("map").getAsString() : "",
                data.has("rank") ? data.get("rank").getAsString() : "",
                data.has("is_flagship") && data.get("is_flagship").getAsBoolean(),
                data.has("is_mvp") && data.get("is_mvp").getAsBoolean());
    }

    /**
     * Adds a tracked calculation and returns the tag used for its row.
     */
    public int addTrack(JsonObject data) {
        count += 1;
        trackValues.append(count, data.toString());
        return count;
    }

    public void removeTrack(int tag) {
        trackValues.remove(tag);
    }

    /**
     * Rebuilds the rows restored from the database with the current ship data.
     */
    public List<JsonObject> getRestoredTrackItems() {
        List<JsonObject> result = new ArrayList<>();
        JsonArray shipData = dbHelper.getJsonArrayValue(KcaConstants.DB_KEY_SHIPIFNO);
        if (shipData == null) shipData = new JsonArray();

        JsonObject shipIndex = new JsonObject();
        for (int i = 0; i < shipData.size(); i++) {
            JsonObject item = shipData.get(i).getAsJsonObject();
            String key = item.get("api_id").getAsString();
            shipIndex.add(key, item);
        }

        JsonArray savedData = dbHelper.getJsonArrayValue(KcaConstants.DB_KEY_EXPCALTRK);
        if (savedData != null) {
            for (int i = 0; i < savedData.size(); i++) {
                JsonObject item = savedData.get(i).getAsJsonObject();
                String key = item.get("api_id").getAsString();
                if (shipIndex.has(key)) {
                    int mapexp = item.get("mapexp").getAsInt();
                    int currentLv = shipIndex.getAsJsonObject(key).get("api_lv").getAsInt();
                    int currentExp = shipIndex.getAsJsonObject(key).getAsJsonArray("api_exp").get(0).getAsInt();
                    int targetExp = item.get("target_exp").getAsInt();
                    int remainexp = Math.max(0, targetExp - currentExp);
                    item.addProperty("current_lv", currentLv);
                    item.addProperty("current_exp", currentExp);
                    item.addProperty("counter", (int) Math.ceil((double) remainexp / mapexp));
                    result.add(item);
                }
            }
        }
        return result;
    }

    /**
     * Persists the tracked calculations.
     */
    public void saveTracks() {
        JsonArray data = new JsonArray();
        for (int i = 0; i < trackValues.size(); i++) {
            int k = trackValues.keyAt(i);
            if (k <= count) {
                JsonObject val = JsonParser.parseString(trackValues.get(k)).getAsJsonObject();
                data.add(val);
            }
        }
        dbHelper.putValue(KcaConstants.DB_KEY_EXPCALTRK, data.toString());
    }

    public static class ScreenResult {
        public final int mapExp;
        public final int remainExp;
        public final int counter;

        public ScreenResult(int mapExp, int remainExp, int counter) {
            this.mapExp = mapExp;
            this.remainExp = remainExp;
            this.counter = counter;
        }
    }

    /**
     * Display model of one saved plan (business logic stays out of the Compose UI).
     */
    public static class TrackRow {
        public final int tag;
        public final String name;
        public final String levelBefore;
        public final String levelAfter;
        public final String expLeft;
        public final String battle;
        public final String map;
        public final String rank;
        public final boolean flagship;
        public final boolean mvp;

        private TrackRow(int tag, String name, String levelBefore, String levelAfter,
                         String expLeft, String battle, String map, String rank,
                         boolean flagship, boolean mvp) {
            this.tag = tag;
            this.name = name;
            this.levelBefore = levelBefore;
            this.levelAfter = levelAfter;
            this.expLeft = expLeft;
            this.battle = battle;
            this.map = map;
            this.rank = rank;
            this.flagship = flagship;
            this.mvp = mvp;
        }
    }

    private static class StatComparator implements Comparator<JsonObject> {
        @Override
        public int compare(JsonObject o1, JsonObject o2) {
            String sortKey = "api_lv";
            return o2.get(sortKey).getAsInt() - o1.get(sortKey).getAsInt();
        }
    }
}
