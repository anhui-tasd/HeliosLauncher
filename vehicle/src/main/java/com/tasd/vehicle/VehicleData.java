package com.tasd.vehicle;

import com.tasd.launcher.utils.HeliosApi;

import org.json.JSONArray;
import org.json.JSONObject;

final class VehicleData {
    private static final HeliosApi API = new HeliosApi(BuildConfig.HELIOS_USERNAME, BuildConfig.HELIOS_PASSWORD);

    static final String[] SECTIONS = {"基本信息", "电动机", "电池", "车身", "底盘 / 转向", "车轮 / 制动"};
    // Helios field, label, unit.
    static final String[][][] FIELDS = {
            {{"theNameOfTheOwner","车主姓名",""}, {"theBrandOfTheVehicle","车辆品牌",""},
                    {"frameNumber","车架号",""}},
            {{"totalPower","总功率","kW"}, {"totalTorque","总扭矩","N·m"}},
            {{"batteryCapacity","容量","kWh"}, {"batteryBrand","品牌",""},
                    {"consumeElectricity","百公里耗电量","kWh/100 km"}},
            {{"conductor","车长","mm"}, {"vehicleWidth","车宽","mm"},
                    {"heightOfTheCar","车高","mm"}, {"wheelbase","轴距","mm"},
                    {"frontTrack","前轮距","mm"}, {"rearTrack","后轮距","mm"},
                    {"curbWeight","整备质量","kg"}, {"trunkVolume","后备厢容积","L"}},
            {{"driveType","驱动形式",""}, {"frontMountedType","前悬挂",""},
                    {"rearSuspensionType","后悬挂",""}, {"powerSteeringPump","转向助力",""}},
            {{"frontBrakeType","前制动器类型",""}, {"backBrakeType","后制动器类型",""},
                    {"parkingBrakeType","驻车制动类型",""}, {"frontTireType","前轮胎规格",""},
                    {"rearTireType","后轮胎规格",""}, {"wheelHubMaterial","轮毂材质",""},
                    {"spareTireSpecifications","备胎规格",""}}
    };
    static final String[] WHEELS = {"左前", "右前", "左后", "右后"};
    // Helios uses "letf" for the rear left wheel.
    static final String[] KEYS = {"leftFrontTirePressure", "rightFrontTirePressure",
            "letfBackTirePressure", "rightBackTirePressure"};

    JSONObject car = new JSONObject();
    JSONArray history = new JSONArray();
    JSONArray rules = new JSONArray();
    String emptyMessage = "暂无胎压记录";
    String status = "Helios 连接中";

    static VehicleData load() {
        VehicleData data = new VehicleData();
        try {
            JSONArray cars = API.get("/getInfo").getJSONArray("cars");
            if (cars.length() == 0) {
                data.status = "未绑定车辆";
                return data;
            }
            JSONObject selected = cars.getJSONObject(0);
            for (int i = 0; i < cars.length(); i++) {
                if (cars.getJSONObject(i).optInt("isDefault") == 1) selected = cars.getJSONObject(i);
            }
            String id = String.valueOf(selected.getLong("carId"));
            data.car = API.get("/bs-car/car/" + id).getJSONObject("data");
            data.status = "Helios · " + data.car.optString("carName", "车辆 " + id);
            data.history = API.get("/bs-car/pressureDetection/list?carId=" + id)
                    .getJSONArray("rows");
            data.rules = API.get("/bs-car/tirePressureWarning/list?carId=" + id)
                    .getJSONArray("rows");
        } catch (Exception e) {
            android.util.Log.w("VehicleData", "Helios load failed", e);
            data.emptyMessage = "胎压数据获取失败";
            data.status = data.car.length() == 0 ? "车辆信息获取失败" : "Helios · 胎压数据不完整";
        }
        return data;
    }

    static String time(JSONObject row) {
        return row.optString("updateTime", row.optString("createTime", "时间未知"));
    }

    String advice(JSONObject row, int wheel) {
        double value = row.optDouble(KEYS[wheel]);
        if (Double.isNaN(value)) return "读数缺失，请复查";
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
