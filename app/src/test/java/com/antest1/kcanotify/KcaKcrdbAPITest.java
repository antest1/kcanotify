package com.antest1.kcanotify;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.junit.Test;

public class KcaKcrdbAPITest {
    private static JsonObject obj(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    private static JsonArray arr(String json) {
        return JsonParser.parseString(json).getAsJsonArray();
    }

    @Test
    public void questItemCollectsSelectNoInOrder() {
        JsonObject data = obj("{\"api_material\":[0,0,0,0]}");
        JsonObject body = KcaKcrdbAPI.buildQuestItem(
                "api%5Ftoken=abc&api_verno=1&api_select_no3=3&api_quest_id=374&api_select_no2=2&api_select_no=1", data);
        assertEquals(374, body.get("api_quest_id").getAsInt());
        assertEquals(arr("[1,2,3]"), body.get("api_select_no"));
        assertEquals(data, body.get("data"));
        assertFalse(body.toString().contains("abc"));
    }

    @Test
    public void questItemWithoutSelectNoHasNoField() {
        JsonObject body = KcaKcrdbAPI.buildQuestItem("api_token=abc&api_verno=1&api_quest_id=216", obj("{}"));
        assertEquals(216, body.get("api_quest_id").getAsInt());
        assertFalse(body.has("api_select_no"));
    }

    @Test
    public void questItemNeedsQuestIdAndData() {
        assertNull(KcaKcrdbAPI.buildQuestItem("api_verno=1", obj("{}")));
        assertNull(KcaKcrdbAPI.buildQuestItem("api_quest_id=216", null));
    }

    @Test
    public void questListDropsPadding() {
        JsonArray list = KcaKcrdbAPI.filterQuestList(arr("[{\"api_no\":216},-1,-1]"));
        assertEquals(1, list.size());
        assertEquals(0, KcaKcrdbAPI.filterQuestList(null).size());
    }

    @Test
    public void questListIsSentOnlyWhenItChanges() {
        KcaKcrdbAPI api = new KcaKcrdbAPI();
        JsonArray all = arr("[{\"api_no\":216,\"api_state\":1},{\"api_no\":214,\"api_state\":1}]");
        assertTrue(api.hasQuestListChange(0, all));
        assertFalse(api.hasQuestListChange(0, all));
        // a progress change in the same quests is a change
        assertTrue(api.hasQuestListChange(0, arr("[{\"api_no\":216,\"api_state\":2},{\"api_no\":214,\"api_state\":1}]")));

        // other tabs: only a quest not seen yet
        assertFalse(api.hasQuestListChange(1, arr("[{\"api_no\":216,\"api_state\":2}]")));
        assertTrue(api.hasQuestListChange(1, arr("[{\"api_no\":303,\"api_state\":1}]")));
        assertFalse(api.hasQuestListChange(1, arr("[{\"api_no\":303,\"api_state\":1}]")));
    }

    @Test
    public void jstDayStartsOnSunday() {
        // 2026-12-12 14:59:59 UTC = Saturday 23:59:59 JST
        assertEquals(6, KcaKcrdbAPI.getJstDay(1797087599000L));
        // 2026-12-12 15:00:00 UTC = Sunday 00:00:00 JST
        assertEquals(0, KcaKcrdbAPI.getJstDay(1797087600000L));
    }

    @Test
    public void remodelNeedsFlagshipAndHelper() {
        assertNull(KcaKcrdbAPI.buildRemodelSlotlist(187, 0, 0, arr("[]")));
        assertNull(KcaKcrdbAPI.buildRemodelSlotlist(0, 204, 0, arr("[]")));
        JsonObject body = KcaKcrdbAPI.buildRemodelSlotlist(187, 204, 3, arr("[{\"api_id\":802}]"));
        assertEquals(187, body.get("flag_ship_id").getAsInt());
        assertEquals(204, body.get("helper_ship_id").getAsInt());
        assertEquals(3, body.get("day").getAsInt());
    }

    @Test
    public void remodelDetailSkipsDefaultRecipes() {
        assertNull(KcaKcrdbAPI.buildRemodelSlotlistDetail(187, 204, 0, 101, 2, 0, obj("{}")));
        JsonObject body = KcaKcrdbAPI.buildRemodelSlotlistDetail(187, 204, 0, 802, 13, 4, obj("{}"));
        assertEquals(13, body.get("api_slot_id").getAsInt());
        assertEquals(4, body.get("api_slot_level").getAsInt());
    }

    @Test
    public void remodelSlotDropsPlayerData() {
        JsonObject data = obj("{\"api_remodel_flag\":1,\"api_remodel_id\":[174,174],"
                + "\"api_after_material\":[1,2,3,4,5,6,7,8],"
                + "\"api_after_slot\":{\"api_id\":12345,\"api_slotitem_id\":174,\"api_locked\":1,\"api_level\":8},"
                + "\"api_use_slot_id\":[23456]}");
        JsonObject body = KcaKcrdbAPI.buildRemodelSlot(187, 476, 0, 388, 0, data);
        assertEquals(174, body.get("api_slot_id").getAsInt());
        assertEquals(7, body.get("api_slot_level").getAsInt());
        assertEquals(0, body.get("api_certain_flag").getAsInt());
        JsonObject sent = body.getAsJsonObject("data");
        assertFalse(sent.has("api_after_material"));
        assertFalse(sent.has("api_use_slot_id"));
        assertEquals(1, sent.get("api_use_slot_num").getAsInt());
        assertEquals(obj("{\"api_slotitem_id\":174,\"api_level\":8}"), sent.get("api_after_slot"));
        // the game data is left as it was
        assertTrue(data.has("api_use_slot_id"));
        assertTrue(data.getAsJsonObject("api_after_slot").has("api_id"));
    }

    @Test
    public void remodelSlotIntoAnotherItemWasAtTen() {
        JsonObject data = obj("{\"api_remodel_flag\":1,\"api_remodel_id\":[2,50],"
                + "\"api_after_slot\":{\"api_id\":1,\"api_slotitem_id\":50,\"api_level\":0}}");
        JsonObject body = KcaKcrdbAPI.buildRemodelSlot(187, 204, 0, 500, 1, data);
        assertEquals(2, body.get("api_slot_id").getAsInt());
        assertEquals(10, body.get("api_slot_level").getAsInt());
    }

    @Test
    public void remodelSlotSkipsFailures() {
        JsonObject failed = obj("{\"api_remodel_flag\":0,\"api_remodel_id\":[174,174]}");
        assertNull(KcaKcrdbAPI.buildRemodelSlot(187, 476, 0, 388, 0, failed));
    }

    @Test
    public void recoverIsSentWithoutHelperButNeedsLevel() {
        JsonObject data = obj("{\"api_recover_flag\":1}");
        JsonObject body = KcaKcrdbAPI.buildRemodelSlotRecover(187, 0, 6, 382, 145, 6, 1, data);
        assertEquals(0, body.get("helper_ship_id").getAsInt());
        assertEquals(1, body.get("api_dev_num").getAsInt());
        assertEquals(1, body.get("api_recover_flag").getAsInt());
        assertNull(KcaKcrdbAPI.buildRemodelSlotRecover(187, 305, 6, 382, 145, 0, 1, data));
    }

    @Test
    public void eventRewardNeedsEventItems() {
        JsonObject result = obj("{\"api_get_eventitem\":[{\"api_type\":1,\"api_id\":57,\"api_value\":3}],"
                + "\"api_select_reward_dict\":{\"541\":[]},\"api_get_ship\":{}}");
        JsonObject body = KcaKcrdbAPI.buildEventReward(61, 5, 4, result);
        assertEquals(4, body.get("difficulty").getAsInt());
        assertTrue(body.has("api_select_reward_dict"));
        assertFalse(body.has("api_get_ship"));
        assertNull(KcaKcrdbAPI.buildEventReward(61, 5, 0, result));
        assertNull(KcaKcrdbAPI.buildEventReward(61, 5, 4, obj("{}")));
    }
}
