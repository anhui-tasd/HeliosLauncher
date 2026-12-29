package com.tasd.vehicle;

import com.tasd.launcher.utils.HeliosApi;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Comparator;
import java.util.List;

final class VehicleData {
    private static final HeliosApi API = new HeliosApi(BuildConfig.HELIOS_USERNAME, BuildConfig.HELIOS_PASSWORD);

    static final String[] SECTIONS = {"基本信息", "电动机", "电池", "车身", "底盘 / 转向", "车轮 / 制动"};
    // Helios field, label, unit, local fallback.
    static final String[][][] FIELDS = {
            {{"carName","车辆名称","","特斯拉"}, {"carModels","车型","","Model Y"}, {"licenseTag","车牌号","","沪A00000"},
                    {"theNameOfTheOwner","车主姓名","","星河一号"}, {"theBrandOfTheVehicle","车辆品牌","","特斯拉"},
                    {"frameNumber","车架号","","LOCALMY0000000001"}, {"temperature","当前温度","℃","20"}},
            {{"totalPower","总功率","kW","220"}, {"totalTorque","总扭矩","N·m","440"}},
            {{"remainingPower","剩余电量","%","80"}, {"enduranceMileage","续航里程","km","420"},
                    {"chargingStatus","充电状态","","未充电"}, {"batteryCapacity","容量","kWh","60"}, {"batteryBrand","品牌","","宁德时代"},
                    {"consumeElectricity","百公里耗电量","kWh/100 km","13.9"}},
            {{"conductor","车长","mm","4750"}, {"vehicleWidth","车宽","mm","1921"},
                    {"heightOfTheCar","车高","mm","1624"}, {"wheelbase","轴距","mm","2890"},
                    {"frontTrack","前轮距","mm","1636"}, {"rearTrack","后轮距","mm","1636"},
                    {"curbWeight","整备质量","kg","1929"}, {"trunkVolume","后备厢容积","L","854"}},
            {{"driveType","驱动形式","","后置后驱"}, {"frontMountedType","前悬挂","","双叉臂独立悬挂"},
                    {"rearSuspensionType","后悬挂","","多连杆独立悬挂"}, {"powerSteeringPump","转向助力","","电动助力"}},
            {{"frontBrakeType","前制动器类型","","通风盘式"}, {"backBrakeType","后制动器类型","","通风盘式"},
                    {"parkingBrakeType","驻车制动类型","","电子驻车"}, {"frontTireType","前轮胎规格","","255/45 R19"},
                    {"rearTireType","后轮胎规格","","255/45 R19"}, {"wheelHubMaterial","轮毂材质","","铝合金"},
                    {"spareTireSpecifications","备胎规格","","无备胎"}}
    };
    static final String[] WHEELS = {"左前", "右前", "左后", "右后"};
    // Helios uses "letf" for the rear left wheel.
    static final String[] KEYS = {"leftFrontTirePressure", "rightFrontTirePressure",
            "letfBackTirePressure", "rightBackTirePressure"};

    JSONObject car = new JSONObject();
    final List<JSONObject> records = new ArrayList<>();
    private JSONArray rules = new JSONArray();
    String emptyMessage = "暂无胎压记录";
    String status = "正在获取车辆信息";

    static VehicleData load() {
        VehicleData data = new VehicleData();
        try {
            JSONArray cars = API.get("/getInfo").getJSONArray("cars");
            if (cars.length() == 0) {
                data.status = data.emptyMessage = "未绑定车辆";
                return data;
            }
            JSONObject selected = cars.getJSONObject(0);
            for (int i = 0; i < cars.length(); i++) {
                JSONObject link = cars.getJSONObject(i);
                if (link.optInt("isDefault") == 1) {
                    selected = link;
                    break;
                }
            }
            long id = selected.getLong("carId");
            data.car = selected.isNull("car") ? API.get("/bs-car/car/" + id).getJSONObject("data")
                    : selected.getJSONObject("car");
            data.status = data.car.optString("carName", "") + "  " + data.car.optString("carModels", "");
            data.loadState(id);
            JSONArray rows = API.get("/bs-car/pressureDetection/list?carId=" + id).getJSONArray("rows");
            for (int i = 0; i < rows.length(); i++) data.records.add(rows.getJSONObject(i));
            data.records.sort(Comparator.comparing(VehicleData::time).reversed());
            if (!data.records.isEmpty())
                data.rules = API.get("/bs-car/tirePressureWarning/list?carId=" + id).getJSONArray("rows");
        } catch (Exception e) {
            android.util.Log.w("VehicleData", "Helios load failed", e);
            data.emptyMessage = "胎压数据获取失败";
            if (data.car.length() == 0) data.status = "车辆信息获取失败";
        }
        return data;
    }

    private void loadState(long id) {
        try {
            JSONObject state = API.get("/bs-vehicle-owner/carInfo/getByCarId/" + id).getJSONObject("data");
            for (String key : new String[]{"temperature", "remainingPower", "enduranceMileage"})
                if (!state.isNull(key)) car.put(key, state.get(key));
            switch (state.optInt("chargingStatus", -1)) {
                case 0: car.put("chargingStatus", "未充电"); break;
                case 5: car.put("chargingStatus", "已接通"); break;
                case 6: car.put("chargingStatus", "已断开"); break;
                case 7: car.put("chargingStatus", "充电中"); break;
                case 8: car.put("chargingStatus", "充电结束"); break;
            }
        } catch (Exception e) {
            android.util.Log.w("VehicleData", "Vehicle state unavailable", e);
        }
    }

    // Fixed practice readings stay in this activity and never enter an API request.
    void addLocalReading() {
        Map<String, Object> values = new HashMap<>();
        values.put("local", true);
        values.put("updateTime", LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
        double[] pressure = {2.9, 2.5, 2.9, 3.2};
        for (int i = 0; i < KEYS.length; i++) values.put(KEYS[i], pressure[i]);
        records.add(0, new JSONObject(values));
    }

    static String time(JSONObject row) {
        if (row.optBoolean("local")) return "本机  " + row.optString("updateTime");
        return row.optString("updateTime", row.optString("createTime", "时间未知"));
    }

    String advice(JSONObject row, int wheel) {
        double value = row.optDouble(KEYS[wheel]);
        if (Double.isNaN(value)) return "读数缺失，请复查";
        if (row.optBoolean("local")) {
            if (value < 2.7) return "偏低，复核冷胎压力及密封情况";
            if (value > 3.1) return "偏高，冷胎时对照车辆标牌复核";
            return "定期复核冷胎压力";
        }
        for (int i = 0; i < rules.length(); i++) {
            JSONObject rule = rules.optJSONObject(i);
            if (rule != null && value >= rule.optDouble("warningThresholdMin")
                    && value <= rule.optDouble("warningThresholdMax"))
                return rule.optString("maintenanceAdvice", "请按车辆标牌复核");
        }
        String[] notes = row.optString("careRecommendations").split("[;；]");
        for (String note : notes) if (note.contains(WHEELS[wheel])) return note;
        return "未配置阈值，请按车辆标牌复核";
    }
}
