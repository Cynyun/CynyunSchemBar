package code;

import arc.math.Mathf;
import arc.struct.ObjectMap;

/**
 * 用户覆盖的尺寸数值：键 → 逻辑像素，桌面与手机各一张表。
 *
 * 只存与默认值不同的项（diff）：文件小，而且以后调默认值时，用户没动过的项会自动跟随新默认。
 * 单位沿用 BarConfig 的约定——逻辑像素，读的时候过 u() 才是屏幕像素。
 *
 * 为什么分两张表：桌面左留白默认 8、手机 6，在 PC 上调到 20 之后手机拿同一个值会宽得离谱。
 * 和 BarConfig.mainWidth / mainWidthMobile 的先例一致，两边互不干扰。
 *
 * 这里只管内存，写盘与读盘在 {@link BarConfig}（settings.tuning 节点）。
 */
public final class BarTuning{

    private static final ObjectMap<String, Float> desktop = new ObjectMap<>(), mobile = new ObjectMap<>();

    private BarTuning(){
    }

    private static ObjectMap<String, Float> table(){
        return table(BarTheme.mobile);
    }

    static ObjectMap<String, Float> table(boolean mobile){
        return mobile ? BarTuning.mobile : desktop;
    }

    /** 当前设备的覆盖值（逻辑像素）；没覆盖返回 NaN。 */
    public static float get(String key){
        ObjectMap<String, Float> map = table();
        return map.containsKey(key) ? map.get(key, 0f) : Float.NaN;
    }

    /** 写当前设备的覆盖值；与默认值相同就存成“没覆盖”，这样文件里不会留一条无意义的记录。 */
    public static void set(String key, float value){
        set(BarTheme.mobile, key, value);
    }

    /** 显式指定设备：读盘时 BarTheme.mobile 只是当前设备，另一张表也要能写。 */
    static void set(boolean mobile, String key, float value){
        BarMetricSpec spec = BarMetricSpec.byKey(key);
        // 未注册的键（老版本写进去的、手改文件写错的）一律忽略，不给界面机会显示一个不存在的项
        if(spec == null) return;

        float v = Mathf.clamp(value, spec.min, spec.max);
        ObjectMap<String, Float> map = table(mobile);
        if(Math.abs(v - (mobile ? spec.mobile : spec.desktop)) < 1e-4f){
            map.remove(key);
        }else{
            map.put(key, v);
        }
    }

    public static void clearAll(){
        desktop.clear();
        mobile.clear();
    }
}
