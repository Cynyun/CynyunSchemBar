package code;

import arc.Core;
import arc.graphics.Color;
import arc.math.Mathf;
import arc.scene.ui.Label;
import arc.scene.ui.layout.Table;
import arc.struct.Seq;

/**
 * 设置浮窗：风格与主面板一致（半透明 + 线框），分「外观 / 布局」两页。
 *
 * 外观：5 个颜色 + 面板不透明度。颜色改动即时生效（取色器直接改 BarTheme 的 Color 实例）。
 * 布局：留白与滚动条宽度（见 {@link BarMetricSpec}）。拖滑条即时重排主面板，松手才写盘。
 *
 * 只放真正生效的项：没有实现的开关/滑条不放上来，免得点了没反应。加一项可调数值的代价 =
 * 在 BarMetricSpec 里加一行 + 把 BarMetrics 对应的 getter 改成 tn(...)，本文件不用动。
 *
 * 本窗自己不跟着实时重建（行高也来自 BarMetrics，每拖一帧重建的话滑条会在指针下跳），
 * 新尺寸在下次打开时取到；切页时按内容重算高度。
 */
public class BarSettingsWindow extends BarWindow{

    private static final int PAGE_APPEARANCE = 0, PAGE_LAYOUT = 1;

    /** 「布局」页的一行：滑条 + 数值（点它精确输入）+ 复位。sync() 要按 spec 回填。 */
    private static class TuneRow{
        final BarMetricSpec spec;
        final BarSlider slider;
        final BarButton value;

        TuneRow(BarMetricSpec spec, BarSlider slider, BarButton value){
            this.spec = spec;
            this.slider = slider;
            this.value = value;
        }
    }

    private BarSlider opacitySlider;
    private Label opacityValue;
    private BarButton resetBtn;

    private BarButton appearanceBtn, layoutBtn;
    /** 当前页的行容器：切页整块重建，和主面板 rebuild() 同一套路。 */
    private final Table pageBody = new Table();
    /**
     * 行容器外层再套一层纵向滚动：手机上「布局」页有 10 行，窗口高度被屏幕夹住后
     * 下面几行和「关闭」按钮会跑到屏幕外，套上滚动才点得到。
     */
    private final BarScroll pageScroll = new BarScroll(pageBody, false);
    private int page = PAGE_APPEARANCE;
    /** 当前页的布局滑条；切页时清空，外观页时为空。 */
    private final Seq<TuneRow> tuneRows = new Seq<>();

    /** “恢复默认”的二次确认窗口，3 秒不用就自动复原。 */
    private boolean resetArmed;
    private float resetTimer;

    public BarSettingsWindow(){
        super(BarMetrics.settingsW(), BarMetrics.settingsH());

        margin(BarMetrics.settingsMargin());
        defaults().pad(BarMetrics.sp2());
        top();

        Table head = new Table();
        head.add(BarTheme.accentText("设 置")).growX().left();
        head.add(new BarCloseButton().onClick(Start::closeSettings)).size(BarMetrics.icon());
        add(head).growX().height(BarMetrics.settingsHeadH()).row();

        add(new BarDivider()).growX().height(BarMetrics.hairline())
            .padTop(BarMetrics.settingsSepTop()).padBottom(BarMetrics.settingsSepBottom()).row();

        // ---------------------------------------------------------------- 页签
        Table tabs = new Table();
        tabs.defaults().growX().height(BarMetrics.settingsTabH()).pad(BarMetrics.sp2());
        appearanceBtn = new BarButton("外观").borderless(true).stateful(true)
            .onClick(() -> showPage(PAGE_APPEARANCE));
        layoutBtn = new BarButton("布局").borderless(true).stateful(true)
            .onClick(() -> showPage(PAGE_LAYOUT));
        tabs.add(appearanceBtn);
        tabs.add(layoutBtn);
        add(tabs).growX().row();

        pageBody.top();
        add(pageScroll).grow().row();

        // ---------------------------------------------------------------- 底部按钮
        Table btns = new Table();
        btns.defaults().growX().height(BarMetrics.settingsBtnH()).pad(BarMetrics.sp2());
        resetBtn = new BarButton("恢复默认").onClick(this::onReset);
        btns.add(resetBtn);
        btns.add(new BarButton("关闭").accent(true).onClick(Start::closeSettings));
        add(btns).growX().padTop(BarMetrics.settingsBtnRowPad()).row();

        // 高度取表格自己的 pref：手写常量去猜会因为每行 pad 累加而差几像素，底部按钮被挤出去
        showPage(PAGE_APPEARANCE);
        sync();
    }

    @Override
    protected BarConfig.WindowState state(){
        return BarConfig.settingsWindow;
    }

    @Override
    protected void defaultSpawn(){
        float w = Core.graphics.getWidth(), h = Core.graphics.getHeight();
        // 默认屏幕正中；离四边都远大于 SNAP，所以初始是自由态
        setPosition(Mathf.round(Math.max(0f, (w - width) / 2f)), Mathf.round(Math.max(0f, (h - height) / 2f)));
    }

    /** 设置窗也是临时窗：开着的时候常驻面板不能盖住它（手机屏小，一盖就点不到）。 */
    @Override
    protected boolean transientWindow(){
        return true;
    }

    // ------------------------------------------------------------------ 分页

    /** 切页：重建行 → 按内容重算窗口高度。 */
    private void showPage(int p){
        page = p;
        appearanceBtn.setChecked(p == PAGE_APPEARANCE);
        layoutBtn.setChecked(p == PAGE_LAYOUT);

        pageBody.clearChildren();
        tuneRows.clear();

        if(p == PAGE_APPEARANCE) buildAppearance();
        else buildLayout();

        // 换页从顶部看起：上一页滚到一半的位置对新内容没有意义
        pageScroll.setScrollYForce(0f);

        resizeToFit();
    }

    /** 高度跟着当页内容走：顶边保持不动，超出屏幕就往上收。 */
    private void resizeToFit(){
        float oldH = height;
        // 字号可能刚被改过：常驻控件（页签、标题、底部按钮）先补刷，再量 pref，
        // 否则窗口高度按旧字号算，底部按钮又被挤出可视区
        BarTheme.syncFontScale(this);
        // 清掉整块行之后 Table 的 pref 不会自动失效，不先 invalidate 会拿到上一页的高度
        pageBody.invalidate();
        invalidate();

        // 内容比屏幕高时不再把窗口撑出屏幕，交给 pageScroll 滚：否则底部按钮点不到
        float maxH = Math.max(BarMetrics.settingsH(),
            Core.graphics.getHeight() - 2f * BarMetrics.settingsMargin());
        setSize(BarMetrics.settingsW(), Math.min(getPrefHeight(), maxH));

        y = Mathf.clamp(y + oldH - height, 0f, Math.max(0f, Core.graphics.getHeight() - height));
        invalidate();

        // 还没挂进场景（构造阶段）就不记位置：否则会把 present 置真，首次打开不回屏幕正中。
        // 已经挂进去但还没 applyLayout() 过（刚重启、刚创建）也不能记：那时 x/y 还是 (0,0)，
        // 按它反推锚点等于把存档永久改成左下角——这正是“设置窗位置不持久化”的成因。
        if(parent != null && hasLaidOut()) captureAnchor(false);
    }

    // ------------------------------------------------------------------ 外观页

    private void buildAppearance(){
        pageBody.add(BarTheme.accentText("· 外观")).growX().left()
            .height(BarMetrics.settingsGroupH()).row();

        colorRow("强调色", BarTheme.accent);
        colorRow("次要文字", BarTheme.dim);
        colorRow("线框", BarTheme.line);
        colorRow("主文字", BarTheme.text);
        colorRow("面板底色", BarTheme.panel);

        Table op = new Table();
        op.add(BarTheme.dimText("不透明度")).width(BarMetrics.settingsNameW()).left();
        opacitySlider = new BarSlider(30f, 80f, Mathf.round(BarTheme.panelOpacity * 100f));
        opacityValue = BarTheme.text(Mathf.round(BarTheme.panelOpacity * 100f) + "%");
        opacityValue.touchable = arc.scene.event.Touchable.disabled;
        opacitySlider.changed = () -> {
            BarTheme.panelOpacity = opacitySlider.value() / 100f;
            opacityValue.setText(Mathf.round(opacitySlider.value()) + "%");
        };
        // 和布局页一致：拖动时只改内存，松手才写盘
        opacitySlider.released = () -> BarConfig.save();
        op.add(opacitySlider).growX().height(BarMetrics.settingsSliderH())
            .padLeft(BarMetrics.sp2()).padRight(BarMetrics.sp6());
        op.add(opacityValue).width(BarMetrics.settingsValueW()).right();
        pageBody.add(op).growX().height(BarMetrics.settingsRowH()).row();
    }

    /** 一行颜色字段：左侧固定宽度的名字，右侧可点击的色块 + hex。 */
    private void colorRow(String title, Color color){
        BarColorField field = new BarColorField(title, color);
        field.openPicker = () -> Start.openPicker(field);

        Table row = new Table();
        row.add(BarTheme.dimText(title)).width(BarMetrics.settingsNameW()).left();
        row.add(field).growX().height(BarMetrics.settingsRowH()).padLeft(BarMetrics.sp2());
        pageBody.add(row).growX().height(BarMetrics.settingsRowH()).row();
    }

    // ------------------------------------------------------------------ 布局页

    /** 按 BarMetricSpec 的分组顺序生成：换组时插一行分组标题，加项不用改这里。 */
    private void buildLayout(){
        String group = null;
        for(BarMetricSpec spec : BarMetricSpec.all){
            if(!spec.group.equals(group)){
                group = spec.group;
                pageBody.add(BarTheme.accentText("· " + group)).growX().left()
                    .height(BarMetrics.settingsGroupH()).padTop(BarMetrics.sp4()).row();
            }
            tuneRow(spec);
        }

        pageBody.add(BarTheme.dimText("拖动即时生效，松手保存")).growX().left()
                .padTop(BarMetrics.sp4()).row();
        pageBody.add(BarTheme.dimText("行高与列宽会随界面字号等比缩放")).growX().left()
                .padTop(BarMetrics.sp4()).row();
        pageBody.add(BarTheme.dimText("低于字高时自动抬高")).growX().left().row();

        // 尺寸不是“一个数值”，是存进 BarConfig 的两个字段，所以单独一个按钮而不是滑条
        Table foot = new Table();
        foot.defaults().growX().height(BarMetrics.settingsBtnH()).pad(BarMetrics.sp2());
        foot.add(new BarButton("重置面板尺寸").onClick(Start::resetPanelSize));
        pageBody.add(foot).growX().padTop(BarMetrics.sp4()).row();
    }

    private void tuneRow(BarMetricSpec spec){
        float v = spec.effective();

        Table row = new Table();
        row.add(BarTheme.dimText(spec.name)).width(BarMetrics.settingsNameW()).left();

        BarSlider slider = new BarSlider(spec.min, spec.max, v);
        slider.step = spec.step;

        // 数值做成按钮：滑条只有 0~40 的整数档，拖到“正好 12”很难，点一下用键盘敲更快
        BarButton value = new BarButton(fmt(spec, v)).borderless(true).ellipsis(true)
            .onClick(() -> promptValue(spec));

        // 单项复位：写回默认值等价于“删掉这条覆盖”（BarTuning.set 自己判断）
        BarButton reset = new BarButton("复位").borderless(true).ellipsis(true)
            .onClick(() -> resetTune(spec));

        slider.changed = () -> {
            BarTuning.set(spec.key, slider.value());
            value.text(fmt(spec, slider.value()));
            // 拖动中只应用（主面板立刻重排），不写盘
            Start.applyMetrics(false);
        };
        // 松手才写盘：拖动过程中每像素 save() 会把磁盘打成筛子
        slider.released = () -> Start.applyMetrics(true);

        // 字号会让本窗口自己的行高一起变，但拖动中重建页面会把正在拖的滑条删掉（touchUp 收不到），
        // 所以只在松手后 defer 一帧再整页重建
        if(BarMetricSpec.KEY_FONT_SCALE.equals(spec.key)){
            slider.released = () -> {
                Start.applyMetrics(true);
                Core.app.post(() -> {
                    showPage(page);
                    sync();
                });
            };
        }

        row.add(slider).growX().height(BarMetrics.settingsSliderH())
            .padLeft(BarMetrics.sp2()).padRight(BarMetrics.sp2());
        row.add(value).size(BarMetrics.settingsValueW(), BarMetrics.settingsRowH());
        row.add(reset).size(BarMetrics.settingsResetW(), BarMetrics.settingsRowH())
            .padLeft(BarMetrics.sp2());

        pageBody.add(row).growX().height(BarMetrics.settingsRowH()).row();
        tuneRows.add(new TuneRow(spec, slider, value));
    }

    /** 点数值：弹输入框，输完夹到范围内并立即生效。 */
    private void promptValue(BarMetricSpec spec){
        new BarPrompt(spec.name, fmt(spec, spec.effective()), "范围 " + fmt(spec, spec.min) + " – " + fmt(spec, spec.max),
            text -> {
            float v;
            try{
                v = Float.parseFloat(text.trim());
            }catch(NumberFormatException e){
                // 手动删空或者敲了字母：当作用户放弃
                return;
            }
            if(Float.isNaN(v)) return;

            // 和滑条一样落在档位上，否则滑条显示 7.4 但肉眼分不出，下次一拖又变了
            v = spec.min + Mathf.round((v - spec.min) / Math.max(1e-4f, spec.step)) * spec.step;

            BarTuning.set(spec.key, v);
            Start.applyMetrics(true);
            sync();
        });
    }

    /** 单项复位：这条覆盖会被删掉，页面立即回填成默认值。 */
    private void resetTune(BarMetricSpec spec){
        BarTuning.set(spec.key, spec.def());
        Start.applyMetrics(true);
        sync();
    }

    /** 数值显示：整数档位不带小数点，0.1 一档给一位，字号这种 0.05 一档给两位。 */
    private static String fmt(BarMetricSpec spec, float v){
        if(spec.step >= 1f) return Integer.toString(Math.round(v));
        return String.format(java.util.Locale.ROOT, spec.step >= 0.1f ? "%.1f" : "%.2f", v);
    }

    // ------------------------------------------------------------------ 同步 / 复位

    @Override
    public void act(float delta){
        super.act(delta);

        if(resetArmed){
            resetTimer -= delta;
            if(resetTimer <= 0f){
                resetArmed = false;
                resetBtn.text("恢复默认");
            }
        }
    }

    /** 把配置回填到控件上（打开设置窗、恢复默认后调用）。 */
    public void sync(){
        if(opacitySlider != null){
            opacitySlider.setValueSilent(Mathf.round(BarTheme.panelOpacity * 100f));
            opacityValue.setText(Mathf.round(BarTheme.panelOpacity * 100f) + "%");
        }

        // 当前页是外观页时这个表是空的，不用管
        for(TuneRow row : tuneRows){
            float v = row.spec.effective();
            row.slider.setValueSilent(v);
            row.value.text(fmt(row.spec, v));
        }

        resetArmed = false;
        resetTimer = 0f;
        resetBtn.text("恢复默认");

        // 字号可能刚被改过（也可能被手改过配置文件）：常驻控件的字号先补刷。
        // present=false 时窗口还没落位，这时 resizeToFit 里的 captureAnchor 会把 (0,0) 当成锚点存下来，
        // 首次打开就会跳到底边——所以要等它真正落过位再重算高度
        BarTheme.syncFontScale(this);
        if(parent != null && state().present) resizeToFit();
    }

    /** 二次点击确认：第一次只改文字，3 秒内再点才真的重置。 */
    private void onReset(){
        if(!resetArmed){
            resetArmed = true;
            resetTimer = 3f;
            resetBtn.text("再点一次确认");
            return;
        }

        resetArmed = false;
        BarConfig.defaults();
        // tuning 也被清空了，主面板必须按默认值重建一次，否则看上去按钮没反应
        Start.applyMetrics(false);
        BarConfig.save();
        // 整页重建：颜色块与滑条都已经被 resetDefaults() 改掉了，只 sync() 刷不到颜色字段
        showPage(page);
        sync();
        Start.resetWindows();
    }
}
