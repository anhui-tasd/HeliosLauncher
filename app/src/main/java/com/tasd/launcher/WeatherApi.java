package com.tasd.launcher;

import android.net.Uri;
import com.tasd.launcher.utils.HeliosApi;
import org.json.JSONObject;

final class WeatherApi {
    private static final String WEATHER = "/bs-weather-report/weather/";

    static JSONObject current() throws Exception {
        return HeliosApi.get(WEATHER + "getCurrentDayData/" + Uri.encode(BuildConfig.WEATHER_CITY))
                .getJSONObject("data");
    }

    static JSONObject detail(long id) throws Exception {
        return HeliosApi.get(WEATHER + id).getJSONObject("data");
    }
}
