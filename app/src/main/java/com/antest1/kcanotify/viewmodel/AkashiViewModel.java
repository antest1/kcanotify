package com.antest1.kcanotify.viewmodel;

import android.app.Application;

import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;

import com.antest1.kcanotify.AkashiDetailActivity;
import com.antest1.kcanotify.KcaApiData;
import com.antest1.kcanotify.KcaConstants;
import com.antest1.kcanotify.KcaDBHelper;
import com.antest1.kcanotify.KcaUtils;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static com.antest1.kcanotify.KcaConstants.PREF_AKASHI_FILTERLIST;
import static com.antest1.kcanotify.KcaConstants.PREF_AKASHI_STARLIST;
import static com.antest1.kcanotify.KcaConstants.PREF_AKASHI_STAR_CHECKED;
import static com.antest1.kcanotify.KcaUtils.getBooleanPreferences;
import static com.antest1.kcanotify.KcaUtils.getStringPreferences;
import static com.antest1.kcanotify.KcaUtils.setPreferences;

/**
 * Business logic for {@link com.antest1.kcanotify.activity.AkashiActivity}: loading improvement
 * data, building the per-day equipment list, and managing star / safe / filter state.
 */
public class AkashiViewModel extends AndroidViewModel {
    private static final int TYPE_MUL = 1000;

    private final KcaDBHelper dbHelper;
    private JsonObject akashiData = new JsonObject();
    private JsonObject akashiDay = new JsonObject();
    private boolean dataLoaded = false;

    public AkashiViewModel(@NonNull Application application) {
        super(application);
        dbHelper = new KcaDBHelper(application, null, KcaConstants.KCANOTIFY_DB_VERSION);
    }

    public boolean init() {
        KcaApiData.setDBHelper(dbHelper);
        KcaUtils.setDefaultGameData(getApplication(), dbHelper);

        JsonObject data = KcaUtils.getJsonObjectFromStorage(getApplication(), "akashi_data.json", dbHelper);
        if (data != null) {
            akashiData = data;
        } else {
            return false;
        }

        data = KcaUtils.getJsonObjectFromStorage(getApplication(), "akashi_day.json", dbHelper);
        if (data != null) {
            akashiDay = data;
        } else {
            return false;
        }

        JsonArray itemData = KcaUtils.getJsonArrayFromStorage(getApplication(), "akashi_reqitems.json", dbHelper);
        if (itemData != null) {
            AkashiDetailActivity.setRequiredItemTranslation(itemData);
        } else {
            return false;
        }

        dataLoaded = true;
        return true;
    }

    public boolean isDataLoaded() {
        return dataLoaded;
    }

    public JsonObject getAkashiData() {
        return akashiData;
    }

    public JsonObject getAkashiDay() {
        return akashiDay;
    }

    public String getFilterCond() {
        return getStringPreferences(getApplication(), PREF_AKASHI_FILTERLIST);
    }

    public boolean isFilterActive() {
        return !getFilterCond().equals("|");
    }

    public boolean isStarChecked() {
        return getBooleanPreferences(getApplication(), PREF_AKASHI_STAR_CHECKED);
    }

    public void setStarChecked(boolean checked) {
        setPreferences(getApplication(), PREF_AKASHI_STAR_CHECKED, checked);
    }

    private boolean getBooleanPreferencesStarChecked() {
        return getStringPreferences(getApplication(), "akashi_star_checked").equals("true");
    }

    public List<com.antest1.kcanotify.KcaAkashiListViewItem> buildAkashiList(
            int day, boolean isSafeChecked, boolean isStarChecked) {
        String starList = getStringPreferences(getApplication(), PREF_AKASHI_STARLIST);
        String filterList = getStringPreferences(getApplication(), PREF_AKASHI_FILTERLIST);

        List<Integer> keylist = new ArrayList<>();
        JsonArray equipList = akashiDay.getAsJsonArray(String.valueOf(day));
        if (equipList == null) {
            return new ArrayList<>();
        }
        for (int i = 0; i < equipList.size(); i++) {
            int equipId = equipList.get(i).getAsInt();
            JsonObject kcItemData = KcaApiData.getKcItemStatusById(equipId, "type");
            if (kcItemData != null) {
                JsonArray typeArray = kcItemData.getAsJsonArray("type");
                int type2 = typeArray.get(2).getAsInt();
                int type3 = typeArray.get(3).getAsInt();
                if (!checkFiltered(filterList, type3)) {
                    keylist.add(type2 * TYPE_MUL + equipId);
                }
            }
        }
        Collections.sort(keylist);

        List<com.antest1.kcanotify.KcaAkashiListViewItem> items = new ArrayList<>();
        for (int key : keylist) {
            int equipId = key % TYPE_MUL;
            if (isStarChecked && !checkStarred(starList, equipId)) continue;
            com.antest1.kcanotify.KcaAkashiListViewItem item = new com.antest1.kcanotify.KcaAkashiListViewItem();
            item.setEquipDataById(equipId);
            item.setEquipImprovementData(akashiData.getAsJsonObject(String.valueOf(equipId)));
            item.setEquipImprovementElement(day, isSafeChecked);
            items.add(item);
        }
        return items;
    }

    private boolean checkStarred(String data, int id) {
        return data.contains(KcaUtils.format("|%d|", id));
    }

    private boolean checkFiltered(String data, int id) {
        return data.contains(KcaUtils.format("|%d|", id));
    }

    public void toggleStar(int equipId) {
        String starred = getStringPreferences(getApplication(), PREF_AKASHI_STARLIST);
        String updated;
        if (starred.contains(KcaUtils.format("|%d|", equipId))) {
            updated = starred.replace(KcaUtils.format("|%d|", equipId), "|");
        } else {
            updated = starred.concat(String.valueOf(equipId)).concat("|");
        }
        setPreferences(getApplication(), PREF_AKASHI_STARLIST, updated);
    }

    public boolean isStarred(int equipId) {
        String starred = getStringPreferences(getApplication(), PREF_AKASHI_STARLIST);
        return starred.contains(KcaUtils.format("|%d|", equipId));
    }

    public String getMaterialCount(int index) {
        JsonArray materialData = dbHelper.getJsonArrayValue(KcaConstants.DB_KEY_MATERIALS);
        if (materialData == null) return null;
        com.google.gson.JsonElement value = materialData.get(index);
        return value.isJsonPrimitive() ? value.getAsString() : value.getAsJsonObject().get("api_value").getAsString();
    }
}
