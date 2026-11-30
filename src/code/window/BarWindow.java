package code;

import arc.Core;
import arc.input.KeyCode;
import arc.math.Mathf;
import arc.scene.Element;
import arc.scene.event.InputEvent;
import arc.scene.event.InputListener;
import arc.scene.event.Touchable;
import arc.scene.ui.Button;
import arc.scene.ui.ScrollPane;
import arc.scene.ui.layout.Table;

/**
 * 所有悬浮窗的公共部分：线框外观、按住空白处拖动、贴边吸附、窗口尺寸变化后的重定位。
 *
 * 位置存法（B 方案）：每轴独立记“贴边 / 自由”两种状态。距边界 <= SNAP 就判定贴边并真正贴到
 * 0 像素；否则记下在“可移动空间”里的比例，窗口变化时按比例跟随。
 * 比例必须按 (W - 窗口宽) 归一化，这样 0/1 正好对应两条边界；按整屏宽归一化会让比例永远到不了 1。
 */
public abstract class BarWindow extends Table{

    private boolean dragging;
    private float dragLastX, dragLastY;

    /** 右下角缩放手柄。只在 enableResize() 之后存在。 */
    private BarResizeGrip grip;
    private float minW, minH;

    /**
     * 是否已经按屏幕尺寸落过位。
     *
     * 新建的窗口 x/y 都是 0，只有 applyLayout() 才会把它挪到存档位置。在那之前的 (0,0)
     * 不是“用户把它拖到左下角”，而是“还没摆”——这时按 x/y 反推锚点，会把存档改写成左下角。
     */
    private boolean laidOut;

    protected BarWindow(float width, float height){
        // Table 负责子元素布局；关闭变换后 Group.draw 用“父坐标偏移”的方式画子元素，
        // 所以这里的 x/y 仍是屏幕坐标，不必手动换算。
        setTransform(false);
        setSize(width, height);

        // 必须是 enabled：childrenOnly 会让 Element.hit 在空白处直接返回 null，事件到不了窗口，
        // 拖动就无从谈起。代价是窗口矩形内的空白处不再允许穿透建造——悬浮窗本来也不该穿透。
        touchable = Touchable.enabled;
        installDrag();
    }

    /**
     * 允许拖动右下角改尺寸。最小值由调用方按内容算好传进来（标题行宽度、列宽等），
     * 这里只负责夹取与保持左上角不动。
     */
    protected void enableResize(float minW, float minH){
        this.minW = Math.max(1f, minW);
        this.minH = Math.max(1f, minH);

        if(grip == null){
            grip = new BarResizeGrip(this, this.minW, this.minH, new BarResizeGrip.Handler(){
                @Override
                public void resize(float w, float h){
                    applyResize(w, h);
                }

                @Override
                public void resized(){
                    // 松手才写盘：拖动过程中每像素 save() 会把磁盘打成筛子。
                    // 顺序有讲究：先让子类把新尺寸写进 config 字段，再由 captureAnchor 算位置并统一
                    // save()。反过来的话文件里先落的是旧尺寸——只要后一步没执行（触摸被取消、
                    // 拖动中关窗），这次缩放就白做了。
                    onResizeEnd();
                    captureAnchor(true);
                }
            });
        }
        addChild(grip);
        invalidate();
    }

    /** Table.clearChildren() 会连手柄一起清掉（收起/展开），换完子表要把它挂回来。 */
    protected void reattachGrip(){
        if(grip != null && grip.parent == null) addChild(grip);
    }

    /**
     * 内容尺寸变了以后更新最小值（设置窗改布局数值时会用到）。
     *
     * 只改字段不够：缩放手柄自己也夹了一遍 minW/minH，不一起更新的话用户仍然能把窗口
     * 拖到比内容还小——手柄和窗口对不上，表现为“拖到某一点就卡住不动了”。
     */
    protected void setMinSize(float w, float h){
        minW = Math.max(1f, w);
        minH = Math.max(1f, h);
        if(grip != null) grip.setMin(minW, minH);
    }

    /** 收起态不该有缩放手柄：窄条尺寸由文字决定。 */
    protected void setGripVisible(boolean visible){
        if(grip != null) grip.visible = visible;
    }

    /** 拖动尺寸中：左上角固定（高度变化时 y 补偿），并夹在屏幕内。 */
    private void applyResize(float w, float h){
        // 左上角固定：能长多宽取决于右边界还剩多少，能长多高取决于上边界到屏幕顶的距离
        float maxW = Math.max(minW, Core.graphics.getWidth() - x);
        float maxH = Math.max(minH, y + height);
        float nw = Mathf.clamp(w, minW, maxW);
        float nh = Mathf.clamp(h, minH, maxH);
        float oldH = height;

        setSize(Mathf.round(nw), Mathf.round(nh));
        y = Mathf.clamp(y + oldH - height, 0f, Math.max(0f, Core.graphics.getHeight() - height));
        invalidate();
        onResize(getWidth(), getHeight());
    }

    /** 尺寸变了，子类在这里重排（选择窗要按新宽度重算列数）。 */
    protected void onResize(float w, float h){
    }

    /** 用户松手：子类在这里把逻辑尺寸写进 config 字段（不要自己 save，紧接着 captureAnchor 会写盘）。 */
    protected void onResizeEnd(){
    }

    @Override
    public void layout(){
        super.layout();
        if(grip != null && grip.parent == this){
            grip.setPosition(width - grip.getWidth(), 0f);
        }
    }

    /** 这个窗口的位置存在哪（由 BarConfig 提供）。 */
    protected abstract BarConfig.WindowState state();

    /** 还没有落盘位置时（首次安装 / 恢复默认）的落点。 */
    protected abstract void defaultSpawn();

    @Override
    public void draw(){
        float a = parentAlpha;
        // 底色浓度由设置窗的“不透明度”滑条控制，默认 0.40，只压暗一点战场
        BarTheme.fill(x, y, width, height, BarTheme.panelOpacity * a);
        BarTheme.frame(x, y, width + 1f, height + 1f, 0.45f * a); // +1 确保右/上边框包住填充

        // 交给 Table 画子元素（validate + 布局 + 绘制）
        super.draw();
    }

    // ------------------------------------------------------------------ 拖动

    private void installDrag(){
        addListener(new InputListener(){
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(pointer != 0 || button != KeyCode.mouseLeft) return false;
                if(isInteractive(event.targetActor)) return false;

                // 点击后的 ui 位于上方；但临时窗（选择蓝图、详情、设置）开着时，
                // 常驻面板去置顶就会盖住它——这正是手机上“选择窗被主面板压住”的成因
                if(!transientAbove()) toFront();

                // 用 stage 坐标的“增量”移动，不去换算父坐标：hudGroup 若带缩放/偏移，增量依然成立
                dragging = true;
                dragLastX = event.stageX;
                dragLastY = event.stageY;
                return true; // 返回 true 后 Scene 会 addTouchFocus，鼠标拖出窗口也能继续收 move 事件
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer){
                if(!dragging) return;
                dragBy(event.stageX - dragLastX, event.stageY - dragLastY);
                dragLastX = event.stageX;
                dragLastY = event.stageY;
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, KeyCode button){
                if(!dragging) return;
                dragging = false;
                // 松手才判定贴边，拖动中途不判定，否则经过边界时会来回抖
                captureAnchor(true);
            }
        });
    }

    /** 临时窗：打开期间必须压在常驻窗口上面。子类覆盖为 true。 */
    protected boolean transientWindow(){
        return false;
    }

    /** 同级里有没有开着的临时窗（自己不算）。只有几个子元素，逐个比一遍比维护层级表可靠。 */
    private boolean transientAbove(){
        if(parent == null) return false;
        for(Element e : parent.getChildren()){
            if(e != this && e instanceof BarWindow && ((BarWindow)e).transientWindow()) return true;
        }
        return false;
    }

    /** 命中的元素只要在交互件里（含其子元素），就不触发拖动。 */
    private boolean isInteractive(Element target){
        for(Element e = target; e != null && e != this; e = e.parent){
            if(e instanceof Button || e instanceof ScrollPane || e instanceof BarControl || e instanceof BarResizeGrip) return true;
        }
        return false;
    }

    /** 按增量移动，并夹在屏幕内，避免被拖到看不见的地方。 */
    private void dragBy(float dx, float dy){
        float maxX = Math.max(0f, Core.graphics.getWidth() - width);
        float maxY = Math.max(0f, Core.graphics.getHeight() - height);
        // 必须落到整数像素：x/y 带小数时，1px 描边和底色会被光栅化到不同像素上，
        // 看起来就是“一拖动，外框相对底色偏了 1px”。
        setPosition(Mathf.round(Mathf.clamp(x + dx, 0f, maxX)), Mathf.round(Mathf.clamp(y + dy, 0f, maxY)));
    }

    // ------------------------------------------------------------------ 布局

    /** 窗口尺寸变化后调用：贴边的继续贴边，自由的按比例跟随，最后统一夹在窗口内。 */
    public void applyLayout(){
        float w = Core.graphics.getWidth(), h = Core.graphics.getHeight();
        // 最小化/切换全屏的瞬间可能拿到 0 尺寸，直接忽略这一次
        if(w <= 0f || h <= 0f) return;
        laidOut = true;

        BarConfig.WindowState st = state();
        if(!st.present){
            defaultSpawn();
            captureAnchor(false);
            return;
        }

        float availW = Math.max(0f, w - width);
        float availH = Math.max(0f, h - height);

        float nx = st.anchorX < 0 ? 0f : st.anchorX > 0 ? availW : Mathf.round(st.ux * availW);
        float ny = st.anchorY < 0 ? 0f : st.anchorY > 0 ? availH : Mathf.round(st.uy * availH);

        setPosition(Mathf.clamp(nx, 0f, availW), Mathf.clamp(ny, 0f, availH));
    }

    /**
     * 记录当前位置：离边界 <= SNAP 的轴标记为贴边并吸到边界，其余轴存归一化比例。
     *
     * @param persist true = 用户拖动结束后调用，顺手写盘；false = 初始化/恢复默认，不写。
     */
    protected void captureAnchor(boolean persist){
        BarConfig.WindowState st = state();
        float availW = Math.max(0f, Core.graphics.getWidth() - width);
        float availH = Math.max(0f, Core.graphics.getHeight() - height);

        st.ux = availW > 0f ? Mathf.clamp(x / availW, 0f, 1f) : 0f;
        st.uy = availH > 0f ? Mathf.clamp(y / availH, 0f, 1f) : 0f;

        // 阈值也跟着 Scl 走：手机上 10 物理像素太窄，手指根本贴不准
        float snap = BarMetrics.snap();
        st.anchorX = x <= snap ? -1 : x >= availW - snap ? 1 : 0;
        st.anchorY = y <= snap ? -1 : y >= availH - snap ? 1 : 0;
        st.present = true;

        // 只动贴边的轴：自由轴保持原值，避免取整误差导致松手瞬间位置微跳
        float nx = st.anchorX < 0 ? 0f : st.anchorX > 0 ? availW : x;
        float ny = st.anchorY < 0 ? 0f : st.anchorY > 0 ? availH : y;
        setPosition(nx, ny);

        if(persist) BarConfig.save();
    }

    /** 是否已经按屏幕尺寸落过位（见 {@link #laidOut}）。 */
    protected boolean hasLaidOut(){
        return laidOut;
    }

    /** 恢复默认位置：丢掉已存的状态，回到 defaultSpawn()。 */
    public void resetToDefault(){
        state().present = false;
        applyLayout();
    }

    public boolean isDragging(){
        return dragging;
    }
}
