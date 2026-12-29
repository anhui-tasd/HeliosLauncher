package com.tasd.launcher.weather;

import android.net.Uri;
import com.tasd.launcher.utils.HeliosApi;
import org.json.JSONArray;
import org.json.JSONObject;

public final class WeatherApi {
    private static final String WEATHER = "/bs-weather-report/weather/";
    private final HeliosApi api;

    public WeatherApi(String username, String password) {
        api = new HeliosApi(username, password);
    }

    public JSONObject current(String city) throws Exception {
        return api.get(WEATHER + "getCurrentDayData/" + Uri.encode(city)).optJSONObject("data");
    }

    public JSONArray week(String city) throws Exception {
        return api.get(WEATHER + "queryLastSevenDaysData/" + Uri.encode(city)).optJSONArray("data");
    }

    public JSONArray list() throws Exception {
        JSONArray all = new JSONArray();
        for (int page = 1; ; page++) {
            JSONObject response = api.get(WEATHER + "list?pageSize=100&pageNum=" + page);
            JSONArray rows = response.getJSONArray("rows");
            for (int i = 0; i < rows.length(); i++) all.put(rows.getJSONObject(i));
            if (rows.length() == 0 || all.length() >= response.optInt("total")) return all;
        }
    }
}
