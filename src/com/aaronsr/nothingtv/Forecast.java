package com.aaronsr.nothingtv;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/** Horas locales de la ciudad, tal como las entrega Open-Meteo con timezone=auto. */
final class Forecast {
    static final String QUERY = "&timezone=auto&forecast_days=6"
            + "&current=temperature_2m,weather_code,is_day,apparent_temperature"
            + "&hourly=temperature_2m,weather_code,is_day,precipitation_probability"
            + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset";
    final ArrayList<Period> hours = new ArrayList<>(), days = new ArrayList<>();
    final String feels, sunrise, sunset, high, low, rain;

    private static String value(JSONObject data, String key, int index, String unit) {
        JSONArray values = data.optJSONArray(key);
        return format(values == null ? Double.NaN : values.optDouble(index), unit);
    }

    private static String format(double number, String unit) {
        return Double.isNaN(number) ? "—" : Math.round(number) + unit;
    }

    private static String time(String iso) {
        return iso.length() >= 16 ? iso.substring(11, 16) : "—";
    }

    static final class Period {
        final String label, high, low, rain;
        final boolean daylight;
        final int code;
        Period(JSONObject data, int index, String label, boolean daily) throws Exception {
            this.label = label;
            code = data.getJSONArray("weather_code").optInt(index, -1);
            daylight = daily || data.getJSONArray("is_day").optInt(index) == 1;
            high = value(data, daily ? "temperature_2m_max" : "temperature_2m", index, "°");
            low = daily ? value(data, "temperature_2m_min", index, "°") : "";
            rain = value(data, daily ? "precipitation_probability_max" : "precipitation_probability", index, "%");
        }
    }

    Forecast(JSONObject data) throws Exception {
        JSONObject current = data.getJSONObject("current");
        JSONObject hourly = data.getJSONObject("hourly"), daily = data.getJSONObject("daily");
        String now = current.getString("time");
        feels = format(current.optDouble("apparent_temperature"), "°");
        sunrise = time(daily.getJSONArray("sunrise").optString(0));
        sunset = time(daily.getJSONArray("sunset").optString(0));
        Period today = new Period(daily, 0, "", true);
        high = today.high;
        low = today.low;
        rain = today.rain;
        JSONArray times = hourly.getJSONArray("time");
        for (int i = 0; i < times.length() && hours.size() < 6; i++) {
            String stamp = times.getString(i);
            if (stamp.compareTo(now) > 0) hours.add(new Period(hourly, i, time(stamp), false));
        }
        for (int i = 1; i <= 5; i++) {
            LocalDate date = LocalDate.parse(daily.getJSONArray("time").getString(i));
            String day = date.getDayOfWeek().getDisplayName(TextStyle.FULL, new Locale("es", "ES"));
            days.add(new Period(daily, i, day.substring(0,1).toUpperCase(Locale.ROOT) + day.substring(1), true));
        }
    }
}
