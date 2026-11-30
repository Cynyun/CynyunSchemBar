package code;

import arc.Core;
import arc.Events;
import arc.util.Log;
import mindustry.Vars;
import mindustry.game.EventType.ClientLoadEvent;
import mindustry.game.EventType.ResizeEvent;

/**
 * 启动器：由 {@link Main} 在 mod 构造时调用 {@link #init()}。
 *
 * 负责三件事：读配置、把主悬浮窗（{@link BarPanel}）挂到 hudGroup、在窗口尺寸变化时重排；
 * 另外提供设置窗与取色器的开关（它们不是常驻窗口，按需创建）。
 */
public class Start{

    private static BarPanel panel;
    private static BarSettingsWindow settings;
    private static BarColorPicker picker;

    /** 只能调一次：重复调用会重复注册 ClientLoadEvent。 */
    public static void init(){
        Events.on(ClientLoadEvent.class, e -> {
            // 设备判定必须早于任何窗口构造：所有尺寸都按 BarTheme.mobile 取双值
            BarTheme.mobile = Vars.mobile;

            // 再读配置：颜色要在任何界面创建之前就位
            BarConfig.load();

            if(Vars.ui == null || Vars.ui.hudGroup == null) return;

            panel = new BarPanel();
            // hudGroup 为 childrenOnly，且只在游戏中可见
            Vars.ui.hudGroup.addChild(panel);
            panel.applyLayout();
            panel.toFront();

            // 手机端排查用：单位是屏幕像素，u(1)=Scl.scl(1) 就是“一个逻辑像素有多大”
            Log.info("[schembar] mobile=@ scl=@ screen=@x@ panel=@x@",
                BarTheme.mobile, BarTheme.u(1f), Core.graphics.getWidth(), Core.graphics.getHeight(),
                panel.getWidth(), panel.getHeight());

            // 窗口尺寸变化：贴边的继续贴边，自由态的按比例跟随。用 Core.graphics 而不是
            // hudGroup 的宽高——后者要等下一次布局才更新，事件里读到的还是旧尺寸。
            Events.on(ResizeEvent.class, ev -> {
                if(panel != null && panel.parent != null) panel.applyLayout();
                if(settings != null && settings.parent != null) settings.applyLayout();
                if(picker != null && picker.parent != null) picker.applyLayout();
            });
        });
    }

    // ------------------------------------------------------------------ 设置窗

    public static void openSettings(){
        if(Vars.ui == null || Vars.ui.hudGroup == null) return;

        if(settings == null) settings = new BarSettingsWindow();
        if(settings.parent == null) Vars.ui.hudGroup.addChild(settings);

        settings.sync();
        settings.applyLayout();
        settings.toFront();
    }

    public static void closeSettings(){
        // 取色器还开着就当作“确定”：颜色本来就是实时应用的
        closePicker();

        if(settings != null){
            settings.remove();
            BarConfig.save();
        }
    }

    // ------------------------------------------------------------------ 取色器

    public static void openPicker(BarColorField field){
        if(Vars.ui == null || Vars.ui.hudGroup == null) return;

        closePicker();
        picker = new BarColorPicker(field);
        Vars.ui.hudGroup.addChild(picker);
        // 位置依赖字段在场景里的坐标，必须先挂进 hudGroup 再算
        picker.applyLayout();
        picker.toFront();
    }

    public static void closePicker(){
        if(picker != null){
            picker.remove();
            picker = null;
        }
    }

    // ------------------------------------------------------------------ 可调数值

    /**
     * 设置窗里拖了布局数值（留白、滚动条宽）之后调用：立刻应用到主面板。
     *
     * @param persist true = 滑条松手，顺手写盘；拖动过程中传 false，不然每帧一次整文件写入。
     *
     * 设置窗自身不跟着重建：它自己的行高也来自 BarMetrics，每拖一帧都重建的话滑条会在指针下跳。
     * 它下次打开时自然取到新尺寸。
     */
    public static void applyMetrics(boolean persist){
        // 取色器按“字段在场景里的坐标”定位，主面板重排后那个坐标就失效了；先关掉，用户再点一次字段
        closePicker();
        if(panel != null && panel.parent != null) panel.onMetricsChanged();
        if(persist) BarConfig.save();
    }

    /** 设置窗「重置面板尺寸」：忘掉本设备存过的宽高，回到默认尺寸后写盘。 */
    public static void resetPanelSize(){
        if(panel != null){
            panel.resetSizeToDefault();
            if(panel.parent != null) panel.applyLayout();
        }
        BarConfig.save();
    }

    // ------------------------------------------------------------------ 恢复默认

    /** 恢复默认要连窗口位置一起重置：位置存在 BarConfig 的 WindowState 里。 */
    public static void resetWindows(){
        if(panel != null) panel.resetToDefault();
        if(settings != null) settings.resetToDefault();
    }
}
