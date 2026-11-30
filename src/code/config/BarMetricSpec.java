package code;

import arc.struct.Seq;

/**
 * 运行时可调项的注册表：设置窗「布局」页的每一行都由这里生成。
 *
 * 加一项可调数值的代价 = 这里加一行 + 把 {@link BarMetrics} 对应的 getter 改成 tn(...)，
 * 设置窗一行代码都不用动。
 *
 * 硬约定：desktop / mobile 必须与 BarMetrics 里 d(desktop, mobile) 的两个参数逐字一致，
 * 否则「恢复默认」会跳一个肉眼可见的差值（滑条回填的值和实际生效的值对不上）。
 *
 * 单位一律是逻辑像素（乘 Scl 才是屏幕像素），和 BarConfig 里存的窗口尺寸同一约定。
 */
public final class BarMetricSpec{

    public static final String GROUP_PANEL = "面板留白";
    public static final String GROUP_GAP = "面板间距";
    public static final String GROUP_SIZE = "面板尺寸";
    public static final String GROUP_FONT = "文字";
    public static final String GROUP_SCROLL = "滚动条";

    /** 字号这一项的键：BarTheme / 设置窗要按它做特殊处理（行高、自身重建）。 */
    public static final String KEY_FONT_SCALE = "ui.fontScale";

    /** 全部可调项，按分组顺序排列（设置窗靠 group 变化来插分组标题）。 */
    public static final Seq<BarMetricSpec> all = new Seq<>();

    static{
        // 四边分开：用户要的是“上下左右各自留多少”，原先左右共用一个值
        add("panel.padTop", "上留白", 8f, 2f, 0f, 40f, GROUP_PANEL);
        add("panel.padBottom", "下留白", 8f, 2f, 0f, 40f, GROUP_PANEL);
        add("panel.padLeft", "左留白", 8f, 6f, 0f, 40f, GROUP_PANEL);
        add("panel.padRight", "右留白", 8f, 6f, 0f, 40f, GROUP_PANEL);

        // 面板内部间距：cellPad 是每行之间的默认垫，colGap 是相邻两列蓝图之间的缝
        add("panel.cellPad", "内容间距", 2f, 1f, 0f, 10f, GROUP_GAP);
        add("panel.colGap", "列间距", 2f, 2f, 0f, 16f, GROUP_GAP);

        // 行高：实际生效值会被 row() 抬到“放得下当前字号”的高度，
        // 所以字号调小后这三个值才有意义（见 BarMetrics.row()）
        add("panel.entryH", "蓝图行高", 28f, 24f, 12f, 60f, GROUP_SIZE);
        add("panel.headH", "序列名行高", 26f, 20f, 10f, 60f, GROUP_SIZE);
        add("panel.tabH", "栏目名行高", 30f, 24f, 10f, 60f, GROUP_SIZE);

        // 全局字号：1.0 = 原样；它同时决定 lineH()，于是所有 row(...) 行高跟着缩
        add(KEY_FONT_SCALE, "界面字号", 1f, 1f, 0.6f, 1.3f, 0.05f, GROUP_FONT);

        // 滚动条：barW 是内容为它让出的宽度，thumbW 是滑块的粗细，
        // inset 是轨道离窗口边的距离，pad 是轨道两端留的空（不贴着首尾内容）
        add("scroll.barW", "滚动条宽度", 6f, 6f, 2f, 16f, GROUP_SCROLL);
        add("scroll.thumbW", "滑块粗细", 2f, 2f, 1f, 8f, GROUP_SCROLL);
        // 上限受条宽约束：实际生效值 = min(这里, 条宽 - 粗细/2)，见 BarMetrics.scrollInset()
        add("scroll.inset", "滚动条边距", 3f, 3f, 0f, 10f, GROUP_SCROLL);
        add("scroll.pad", "滚动条端距", 4f, 3f, 0f, 12f, GROUP_SCROLL);
    }

    /** 配置里的键，也是 BarTuning 的表键。 */
    public final String key;
    /** 设置窗里显示的中文名。 */
    public final String name;
    public final String group;
    /** 默认值（逻辑像素）：桌面 / 手机，必须与 BarMetrics 里成对写的那两个数一致。 */
    public final float desktop, mobile;
    public final float min, max, step;

    private BarMetricSpec(String key, String name, float desktop, float mobile,
                          float min, float max, float step, String group){
        this.key = key;
        this.name = name;
        this.group = group;
        this.desktop = desktop;
        this.mobile = mobile;
        this.min = min;
        this.max = max;
        this.step = step;
    }

    private static void add(String key, String name, float desktop, float mobile,
                            float min, float max, String group){
        all.add(new BarMetricSpec(key, name, desktop, mobile, min, max, 1f, group));
    }

    /** 带小数档位的版本（字号 0.05 一档）。 */
    private static void add(String key, String name, float desktop, float mobile,
                            float min, float max, float step, String group){
        all.add(new BarMetricSpec(key, name, desktop, mobile, min, max, step, group));
    }

    /** 当前设备的默认值（逻辑像素）。 */
    public float def(){
        return BarTheme.mobile ? mobile : desktop;
    }

    /** 当前实际生效的值（逻辑像素）：有覆盖用覆盖，没覆盖用默认。设置窗回填滑条用。 */
    public float effective(){
        float v = BarTuning.get(key);
        return Float.isNaN(v) ? def() : v;
    }

    public static BarMetricSpec byKey(String key){
        for(BarMetricSpec spec : all){
            if(spec.key.equals(key)) return spec;
        }
        return null;
    }
}
