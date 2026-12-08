package cn.garymb.ygomobile.render.spec;
import cn.garymb.ygomobile.render.field.TextureLoader;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.Choreographer;
import android.view.View;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import cn.garymb.ygomobile.AppsSettings;
import cn.garymb.ygomobile.lite.R;
import cn.garymb.ygomobile.utils.BitmapUtil;
import cn.garymb.ygomobile.utils.YGOUtil;

/**
 * Canvas 逐帧绘制视图：内部状态对应 gframe 的 showcard / showcardcode / showcarddif / showcardp，
 * 坐标以 layout_game_right 区域为基准，卡片大图居中显示。由 SpecEffectOverlay 创建并驱动。
 */
class SpecEffectView extends View {

    // 卡面在 640 高虚拟空间中的占比（drawing.cpp：top=150、CARD_IMG_HEIGHT=287、CARD_IMG_WIDTH=200）
    private static final float V_CARD_TOP = 150f;
    private static final float V_SPACE_H = 640f;
    // 虚拟空间宽高同基准：保证横屏不受宽度约束、竖屏按宽度自动缩小
    private static final float V_SPACE_W = 640f;
    private static final float CARD_VW = 200f;
    private static final float CARD_VH = 287f;

    private final Paint bmpPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix flipMatrix = new Matrix();
    private final Map<String, Bitmap> skinCache = new HashMap<>();

    private int effectType = SpecEffectOverlay.EFFECT_NONE;
    private int cardCode = 0;
    private int param = 0;       // 计数器数字 / 猜拳手势打包 / 文字 code
    private String text = null;
    private String subText = null;
    private int[] extraInts = null;
    private final Paint fxPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fxStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float dif = 0f;      // showcarddif
    private float p = 0f;        // showcardp
    private float holdFrames = 0f;
    private float holdCount = 0f;
    private float cardWaitFrames = 0f;   // 卡图迟迟未解码完成的累计帧数（兜底防止动画/闸门永久卡住）
    float speed = 1f;
    boolean running = false;
    private boolean frameScheduled = false;
    private long lastNs = 0L;

    // layout_game_right 区域（窗口坐标）与派生的卡片大图表象
    private int regionLeft, regionTop, regionW, regionH;
    private float cardW, cardH, cardLeft, cardTop, cardRight, cardBottom, cx, s;
    private float textCenterY;
    private float vOriginY;      // 虚拟空间 y=0 对应的窗口坐标（宽度受限缩小时垂直居中）

    private SpecEffectOverlay.OnFinishListener finishListener;

    SpecEffectView(android.content.Context context) {
        super(context);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setFakeBoldText(false);
        shadowPaint.setColor(Color.BLACK);
        shadowPaint.setTextAlign(Paint.Align.CENTER);
        shadowPaint.setFakeBoldText(false);
        fxStrokePaint.setStyle(Paint.Style.STROKE);
        fxStrokePaint.setStrokeJoin(Paint.Join.ROUND);
    }

    void setOnFinishListener(SpecEffectOverlay.OnFinishListener l) {
        this.finishListener = l;
    }

    void setRegion(int left, int top, int w, int h) {
        this.regionLeft = left;
        this.regionTop = top;
        this.regionW = w;
        this.regionH = h;
        computeGeometry();
    }

    private void computeGeometry() {
        if (regionW <= 0 || regionH <= 0) return;
        // 竖屏：大图/阶段文字按区域宽度自动缩小（取高/宽两基准的较小者）；横屏不触发限宽
        s = Math.min(regionH / V_SPACE_H, regionW / V_SPACE_W);
        // 缩小时内容在区域内垂直居中（卡片大图/阶段文字不再钉顶部），横屏时偏移为 0
        vOriginY = regionTop + (regionH - s * V_SPACE_H) / 2f;
        cardH = s * CARD_VH;
        cardW = s * CARD_VW;
        cx = regionLeft + regionW / 2f;
        cardLeft = cx - cardW / 2f;
        cardRight = cx + cardW / 2f;
        cardTop = vOriginY + s * V_CARD_TOP;
        cardBottom = cardTop + cardH;
        textCenterY = vOriginY + s * 330f;
    }

    /** 启动一个特效（对齐 duelclient.cpp 各分支的初值设置） */
    void startCard(int type, int code, int param, float holdFrames,
                   String text, String subText, float difInit, int[] extraInts) {
        this.effectType = type;
        this.cardCode = code;
        this.param = param;
        this.holdFrames = holdFrames;
        this.holdCount = 0f;
        this.text = text;
        this.subText = subText;
        this.extraInts = extraInts;
        this.dif = difInit;
        this.p = 0f;
        computeGeometry();
        startLoop();
        invalidate();
    }

    void stop() {
        running = false;
        effectType = SpecEffectOverlay.EFFECT_NONE;
        dif = 0f;
        p = 0f;
        holdCount = 0f;
        invalidate();
    }

    private void startLoop() {
        running = true;
        lastNs = 0L;
        scheduleFrame();
    }

    /** 确保同一时刻只有一个 Choreographer 回调在排队，避免动画切换（同帧 finish→start）时重复投递 */
    private void scheduleFrame() {
        if (!frameScheduled) {
            frameScheduled = true;
            Choreographer.getInstance().postFrameCallback(frameCallback);
        }
    }

    private void finish() {
        running = false;
        effectType = SpecEffectOverlay.EFFECT_NONE;
        dif = 0f;
        p = 0f;
        holdCount = 0f;
        cardWaitFrames = 0f;
        invalidate();
        if (finishListener != null) finishListener.onFinish();
    }

    private final Choreographer.FrameCallback frameCallback = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            frameScheduled = false;
            if (!running) return;
            float dt = lastNs == 0 ? 1f / 60f : (frameTimeNanos - lastNs) / 1e9f;
            lastNs = frameTimeNanos;
            if (dt > 0.1f) dt = 0.1f;
            step(dt * 60f * speed);
            invalidate();
            if (running) scheduleFrame();
        }
    };

    /** 按帧推进动画状态（对齐 DrawSpec 每帧对 showcarddif/showcardp 的递增） */
    private void step(float fr) {
        if (effectType == SpecEffectOverlay.EFFECT_NONE) return;
        // 卡片大图未解码完成前不推进（对齐 C++ if(showimg==NULL) return）；
        // 约 40 帧仍未解码则强制结束，防止 GameEngine 消息闸门被永久关闭
        if (needsCard(effectType) && card() == null) {
            cardWaitFrames += fr;
            if (cardWaitFrames >= 40f) finish();
            return;
        }
        cardWaitFrames = 0f;
        boolean done = false;
        switch (effectType) {
            case SpecEffectOverlay.EFFECT_ACTIVATE:
                dif += 15 * fr;
                if (dif >= CARD_VH) {
                    effectType = SpecEffectOverlay.EFFECT_ACTIVATE2;
                    dif = 0;
                }
                break;
            case SpecEffectOverlay.EFFECT_ACTIVATE2:
                dif += 15 * fr;
                if (dif >= CARD_VW) done = true;
                break;
            case SpecEffectOverlay.EFFECT_NEGATED:
            case SpecEffectOverlay.EFFECT_COUNTER:
                if (dif < 64) dif += 4 * fr;
                else done = true;
                break;
            case SpecEffectOverlay.EFFECT_FADEIN:
                if (dif < 255) dif += 17 * fr;
                else done = true;
                break;
            case SpecEffectOverlay.EFFECT_SPSUMMON:
                if (dif < 127) dif += 9 * fr;
                else done = true;
                break;
            case SpecEffectOverlay.EFFECT_SUMMON:
                dif += 9 * fr;
                if (dif > 90) dif = 90;
                p += fr;
                if (p >= 60) done = true;
                break;
            case SpecEffectOverlay.EFFECT_RPS:
                if (p < 60) {
                    float dy = -0.333333f * p + 10f;
                    p += fr;
                    if (p < 30) dif += dy * fr;
                } else done = true;
                break;
            case SpecEffectOverlay.EFFECT_TEXT:
                p += fr;
                if (p >= dif + 10) done = true;
                break;
            case SpecEffectOverlay.EFFECT_COIN: {
                int count = (extraInts != null && extraInts.length > 0) ? extraInts.length : 1;
                float total = (count - 1) * 4f + 46f;
                p += fr;
                if (p >= total) done = true;
                break;
            }
            case SpecEffectOverlay.EFFECT_DICE: {
                int count = (extraInts != null && extraInts.length > 0) ? extraInts.length : 1;
                float total = (count - 1) * 4f + 40f;
                p += fr;
                if (p >= total) done = true;
                break;
            }
        }
        if (done) {
            if (holdFrames > 0) {
                holdCount += fr;
                if (holdCount >= holdFrames) finish();
            } else {
                finish();
            }
        }
    }

    private boolean needsCard(int type) {
        return type >= SpecEffectOverlay.EFFECT_ACTIVATE && type <= SpecEffectOverlay.EFFECT_SUMMON;
    }

    private Bitmap card() {
        return cardCode > 0 ? TextureLoader.get().getCardBitmap(cardCode) : null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (effectType == SpecEffectOverlay.EFFECT_NONE || regionW <= 0 || regionH <= 0) return;
        switch (effectType) {
            case SpecEffectOverlay.EFFECT_ACTIVATE:
                drawActivate1(canvas);
                break;
            case SpecEffectOverlay.EFFECT_ACTIVATE2:
                drawActivate2(canvas);
                break;
            case SpecEffectOverlay.EFFECT_NEGATED:
                drawNegated(canvas);
                break;
            case SpecEffectOverlay.EFFECT_FADEIN:
                drawFadeIn(canvas);
                break;
            case SpecEffectOverlay.EFFECT_SPSUMMON:
                drawSpSummon(canvas);
                break;
            case SpecEffectOverlay.EFFECT_COUNTER:
                drawCounter(canvas);
                break;
            case SpecEffectOverlay.EFFECT_SUMMON:
                drawSummonFlip(canvas);
                break;
            case SpecEffectOverlay.EFFECT_RPS:
                drawRps(canvas);
                break;
            case SpecEffectOverlay.EFFECT_TEXT:
                drawPhaseText(canvas);
                break;
            case SpecEffectOverlay.EFFECT_COIN:
                drawCoinToss(canvas);
                break;
            case SpecEffectOverlay.EFFECT_DICE:
                drawDiceToss(canvas);
                break;
        }
        bmpPaint.setAlpha(255);
    }

    // --- case 1：卡片大图 + 遮罩光带自左揭开 ---
    private void drawActivate1(Canvas canvas) {
        Bitmap card = card();
        if (card == null) return;
        canvas.drawBitmap(card, null, cardRect(), bmpPaint);
        Bitmap mask = skin("mask.png");
        if (mask != null) {
            float maskScale = mask.getWidth() / CARD_VH;
            int srcL = clamp((int) ((CARD_VH - dif) * maskScale), 0, mask.getWidth());
            float over = dif > CARD_VW ? dif - CARD_VW : 0;
            int srcR = clamp((int) ((CARD_VH - over) * maskScale), 0, mask.getWidth());
            if (srcR > srcL) {
                float dstR = cardLeft + Math.min(dif, CARD_VW) * s;
                Rect src = new Rect(srcL, 0, srcR, mask.getHeight());
                RectF dst = new RectF(cardLeft, cardTop, dstR, cardBottom);
                canvas.drawBitmap(mask, src, dst, bmpPaint);
            }
        }
    }

    // --- case 2：遮罩继续向右消失 ---
    private void drawActivate2(Canvas canvas) {
        Bitmap card = card();
        if (card == null) return;
        canvas.drawBitmap(card, null, cardRect(), bmpPaint);
        Bitmap mask = skin("mask.png");
        if (mask != null) {
            float maskScale = mask.getWidth() / CARD_VH;
            int srcR = clamp((int) ((CARD_VW - dif) * maskScale), 0, mask.getWidth());
            if (srcR > 0) {
                Rect src = new Rect(0, 0, srcR, mask.getHeight());
                RectF dst = new RectF(cardLeft + dif * s, cardTop, cardRight, cardBottom);
                canvas.drawBitmap(mask, src, dst, bmpPaint);
            }
        }
    }

    // --- case 3：中央缩小无效图标 ---
    private void drawNegated(Canvas canvas) {
        Bitmap card = card();
        if (card == null) return;
        canvas.drawBitmap(card, null, cardRect(), bmpPaint);
        Bitmap neg = skin("negated.png");
        if (neg != null) {
            Rect src = new Rect(0, 0, neg.getWidth(), neg.getHeight());
            canvas.drawBitmap(neg, src, shrinkRect(), bmpPaint);
        }
    }

    // --- case 4：淡入（C++ 使用 154~404 的矩形，略小于整卡） ---
    private void drawFadeIn(Canvas canvas) {
        Bitmap card = card();
        if (card == null) return;
        bmpPaint.setAlpha(clamp((int) dif, 0, 255));
        RectF dst = new RectF(cardLeft, cardTop + 4 * s, cardRight, cardTop + 254 * s);
        canvas.drawBitmap(card, null, dst, bmpPaint);
        bmpPaint.setAlpha(255);
    }

    // --- case 5：特殊召唤放大 + 淡入 ---
    private void drawSpSummon(Canvas canvas) {
        Bitmap card = card();
        if (card == null) return;
        // (dif<<25)>>24 == dif*2，透明度以两倍速升至不透明
        bmpPaint.setAlpha(clamp((int) (dif * 2), 0, 255));
        float hw = dif * 0.69685f * s;
        float hh = dif * s;
        float ccx = cardLeft + 100 * s;   // regionX(660)
        float ccy = cardTop + 127 * s;    // regionY(277)
        RectF dst = new RectF(ccx - hw, ccy - hh, ccx + hw, ccy + hh);
        canvas.drawBitmap(card, null, dst, bmpPaint);
        bmpPaint.setAlpha(255);
    }

    // --- case 6：计数器数字（number.png 320x256 为 5列×4行 1~20 图集，param=value-1 选格；>20 走描边文字兜底） ---
    private void drawCounter(Canvas canvas) {
        Bitmap card = card();
        if (card == null) return;
        canvas.drawBitmap(card, null, cardRect(), bmpPaint);
        RectF dst = shrinkRect();
        Bitmap num = skin("number.png");
        if (num != null) {
            // 图集按 64×64 定格切分（drawing.cpp L1399 硬编码 (showcardp%5)*64,(showcardp/5)*64）：
            // 本工程 number.png 为 320×256，即 5 列 4 行、格内依次是数字 1~20，
            // param = 回合数-1。旧写法取 height/5（=51）作行高，四行的图集会被逐行切歪。
            final int cell = 64;
            int cols = Math.max(1, num.getWidth() / cell);
            int rows = Math.max(1, num.getHeight() / cell);
            if (param >= 0 && param < cols * rows) {
                Rect src = new Rect((param % cols) * cell, (param / cols) * cell,
                        (param % cols + 1) * cell, (param / cols + 1) * cell);
                canvas.drawBitmap(num, src, dst, bmpPaint);
                return;
            }
        }
        // 超过图集范围（如终焉之倒计时 >20）或贴图缺失时，以同款红字黄边绘制数字
        String numStr = String.valueOf(Math.max(1, param + 1));
        float ts = dst.height() * 0.68f;
        fxStrokePaint.setTextAlign(Paint.Align.CENTER);
        fxStrokePaint.setFakeBoldText(true);
        fxStrokePaint.setTextSize(ts);
        fxStrokePaint.setStrokeWidth(Math.max(4f, ts * 0.12f));
        fxStrokePaint.setColor(0xFFFFFF99);
        fxPaint.setStyle(Paint.Style.FILL);
        fxPaint.setTextAlign(Paint.Align.CENTER);
        fxPaint.setFakeBoldText(true);
        fxPaint.setTextSize(ts);
        fxPaint.setColor(0xFFEF3B2D);
        float baseY = dst.centerY() - (fxPaint.ascent() + fxPaint.descent()) / 2f;
        canvas.drawText(numStr, dst.centerX(), baseY, fxStrokePaint);
        canvas.drawText(numStr, dst.centerX(), baseY, fxPaint);
    }

    // --- case 103：抛硬币 3D 翻转动画（MSG_TOSS_COIN） ---
    private void drawCoinToss(Canvas canvas) {
        int[] results = (extraInts != null && extraInts.length > 0) ? extraInts : new int[]{1};
        int n = results.length;
        String headsLabel = "正面", tailsLabel = "反面";
        if (subText != null) {
            int nl = subText.indexOf('\n');
            if (nl >= 0) {
                headsLabel = subText.substring(0, nl);
                tailsLabel = subText.substring(nl + 1);
            }
        }
        int perRow = Math.min(n, 5);
        int rowCount = (n + perRow - 1) / perRow;
        float r = (n == 1 ? 58f : Math.min(48f, 210f / perRow)) * s;
        float gapX = r * 2.45f;
        float gapY = r * 2.35f;
        float baseCenterY = vOriginY + 290f * s - (rowCount - 1) * gapY * 0.5f;

        for (int i = 0; i < n; i++) {
            int row = i / perRow;
            int col = i % perRow;
            int colsInRow = (row == rowCount - 1) ? (n - row * perRow) : perRow;
            float coinX = cx + (col - (colsInRow - 1) * 0.5f) * gapX;
            float restY = baseCenterY + row * gapY;

            float t = Math.max(0f, p - i * 4f);
            boolean isHeads = results[i] != 0;
            float flipDur = 36f;

            float jumpY = 0f;
            float scaleY = 1f;
            float scaleAll = 1f;
            boolean showHeads = isHeads;
            float ringProgress = -1f;

            if (t < flipDur) {
                float u = t / flipDur;
                jumpY = (float) Math.sin(u * Math.PI) * 95f * s;
                float eased = 1f - (1f - u) * (1f - u);
                // 3 整圈（6 半圈）：结束时 theta=6π, cos=1，精确停在最终面
                double theta = eased * 6.0 * Math.PI;
                scaleY = Math.max(0.06f, (float) Math.abs(Math.cos(theta)));
                int halfIdx = (int) Math.floor((theta + Math.PI * 0.5) / Math.PI);
                showHeads = (halfIdx % 2 == 0) ? isHeads : !isHeads;
            } else {
                float b = Math.min(1f, (t - flipDur) / 10f);
                scaleAll = 1f + 0.14f * (float) Math.sin(b * Math.PI);
                if (b < 1f) ringProgress = b;
            }

            // 投影阴影
            float shadowScale = Math.max(0.45f, 1f - jumpY / (160f * s));
            fxPaint.setStyle(Paint.Style.FILL);
            fxPaint.setColor(0x66000000);
            RectF shadowRect = new RectF(
                    coinX - r * 0.85f * shadowScale,
                    restY + r * 0.72f - r * 0.20f * shadowScale,
                    coinX + r * 0.85f * shadowScale,
                    restY + r * 0.72f + r * 0.20f * shadowScale);
            canvas.drawOval(shadowRect, fxPaint);

            float drawY = restY - jumpY;

            // 落地光环
            if (ringProgress >= 0f) {
                float ringR = r * (1.0f + 0.65f * ringProgress);
                int ringAlpha = clamp((int) ((1f - ringProgress) * 210f), 0, 255);
                fxStrokePaint.setColor((isHeads ? 0x00FFD84D : 0x00A8D4FF) | (ringAlpha << 24));
                fxStrokePaint.setStrokeWidth(Math.max(3f, 5f * s * (1f - ringProgress * 0.6f)));
                canvas.drawCircle(coinX, drawY, ringR, fxStrokePaint);
            }

            // 绘制 3D 透视硬币
            canvas.save();
            canvas.translate(coinX, drawY);
            canvas.scale(scaleAll, scaleAll);

            // 翻转到侧边时的金属厚度边缘
            if (scaleY < 0.85f) {
                float edgeShift = 7f * s * (1f - scaleY);
                fxPaint.setStyle(Paint.Style.FILL);
                fxPaint.setColor(showHeads ? 0xFF8C6200 : 0xFF47566B);
                canvas.drawOval(new RectF(-r, -r * scaleY + edgeShift, r, r * scaleY + edgeShift), fxPaint);
            }

            canvas.scale(1f, scaleY);

            // 外圈与币面
            int outerCol = showHeads ? 0xFFF5C542 : 0xFFC8D6E8;
            int innerCol = showHeads ? 0xFFD99518 : 0xFF6B809A;
            int ringCol = showHeads ? 0xFFFFF2A8 : 0xFFEEF5FF;
            int borderCol = showHeads ? 0xFF8C5E00 : 0xFF3E4E63;
            int txtCol = showHeads ? 0xFFFFFBE0 : 0xFFFFFFFF;

            fxPaint.setStyle(Paint.Style.FILL);
            fxPaint.setColor(outerCol);
            canvas.drawCircle(0f, 0f, r, fxPaint);

            fxStrokePaint.setColor(borderCol);
            fxStrokePaint.setStrokeWidth(Math.max(2f, 3.2f * s));
            canvas.drawCircle(0f, 0f, r, fxStrokePaint);

            fxPaint.setColor(innerCol);
            canvas.drawCircle(0f, 0f, r * 0.82f, fxPaint);

            fxStrokePaint.setColor(ringCol);
            fxStrokePaint.setStrokeWidth(Math.max(1.5f, 2.2f * s));
            canvas.drawCircle(0f, 0f, r * 0.76f, fxStrokePaint);

            // 正反面文字
            String label = showHeads ? headsLabel : tailsLabel;
            float fontSize = label.length() <= 2 ? r * 0.56f : r * 0.36f;
            fxPaint.setTextAlign(Paint.Align.CENTER);
            fxPaint.setFakeBoldText(true);
            fxPaint.setTextSize(fontSize);
            float tw = fxPaint.measureText(label);
            if (tw > r * 1.32f) {
                fxPaint.setTextSize(fontSize * (r * 1.32f) / tw);
            }
            float baseY = -(fxPaint.ascent() + fxPaint.descent()) / 2f;
            fxPaint.setColor(0x99000000);
            canvas.drawText(label, 1.5f * s, baseY + 2f * s, fxPaint);
            fxPaint.setColor(txtCol);
            canvas.drawText(label, 0f, baseY, fxPaint);

            canvas.restore();
        }

        // 落地后在下方展示结果横幅（对齐 duelclient.cpp wACMessage 结果提示）
        float bannerStart = (n - 1) * 4f + 32f;
        if (text != null && !text.isEmpty() && p >= bannerStart) {
            float alpha = Math.min(1f, (p - bannerStart) / 6f);
            float bannerY = Math.min(baseCenterY + (rowCount - 1) * gapY + r + 42f * s,
                    regionTop + regionH - 28f * s);
            drawResultBanner(canvas, text, bannerY, alpha, 0xFFF5C542);
        }
    }

    // --- case 104：掷骰子滚动动画（MSG_TOSS_DICE） ---
    private void drawDiceToss(Canvas canvas) {
        int[] results = (extraInts != null && extraInts.length > 0) ? extraInts : new int[]{1};
        int n = results.length;
        int perRow = Math.min(n, 5);
        int rowCount = (n + perRow - 1) / perRow;
        float half = (n == 1 ? 46f : Math.min(40f, 185f / perRow)) * s;
        float gapX = half * 2.6f;
        float gapY = half * 2.5f;
        float baseCenterY = vOriginY + 290f * s - (rowCount - 1) * gapY * 0.5f;

        for (int i = 0; i < n; i++) {
            int row = i / perRow;
            int col = i % perRow;
            int colsInRow = (row == rowCount - 1) ? (n - row * perRow) : perRow;
            float dx = cx + (col - (colsInRow - 1) * 0.5f) * gapX;
            float restY = baseCenterY + row * gapY;

            float t = Math.max(0f, p - i * 4f);
            int finalVal = clamp(results[i], 1, 6);
            float rollDur = 30f;

            float jumpY = 0f;
            float rotDeg = 0f;
            float scaleAll = 1f;
            int faceVal = finalVal;

            if (t < rollDur) {
                float u = t / rollDur;
                jumpY = (float) Math.sin(u * Math.PI) * 80f * s;
                rotDeg = (1f - u) * 540f * ((i % 2 == 0) ? 1f : -1f);
                faceVal = ((int) (t / 3f) + i * 2) % 6 + 1;
            } else {
                float b = Math.min(1f, (t - rollDur) / 10f);
                scaleAll = 1f + 0.12f * (float) Math.sin(b * Math.PI);
            }

            // 阴影
            float shadowScale = Math.max(0.45f, 1f - jumpY / (150f * s));
            fxPaint.setStyle(Paint.Style.FILL);
            fxPaint.setColor(0x66000000);
            canvas.drawOval(new RectF(
                    dx - half * 0.9f * shadowScale, restY + half * 0.85f - half * 0.22f * shadowScale,
                    dx + half * 0.9f * shadowScale, restY + half * 0.85f + half * 0.22f * shadowScale), fxPaint);

            canvas.save();
            canvas.translate(dx, restY - jumpY);
            canvas.rotate(rotDeg);
            canvas.scale(scaleAll, scaleAll);

            float corner = half * 0.30f;
            RectF box = new RectF(-half, -half, half, half);
            fxPaint.setStyle(Paint.Style.FILL);
            fxPaint.setColor(0xFFF9F6EE);
            canvas.drawRoundRect(box, corner, corner, fxPaint);

            fxStrokePaint.setColor(0xFF4A4E59);
            fxStrokePaint.setStrokeWidth(Math.max(2f, 3f * s));
            canvas.drawRoundRect(box, corner, corner, fxStrokePaint);

            drawDicePips(canvas, faceVal, half);
            canvas.restore();
        }

        float bannerStart = (n - 1) * 4f + 26f;
        if (text != null && !text.isEmpty() && p >= bannerStart) {
            float alpha = Math.min(1f, (p - bannerStart) / 6f);
            float bannerY = Math.min(baseCenterY + (rowCount - 1) * gapY + half + 42f * s,
                    regionTop + regionH - 28f * s);
            drawResultBanner(canvas, text, bannerY, alpha, 0xFF7FD4FF);
        }
    }

    private void drawDicePips(Canvas canvas, int face, float half) {
        float off = half * 0.48f;
        float pr = (face == 1 ? half * 0.24f : half * 0.16f);
        fxPaint.setStyle(Paint.Style.FILL);
        fxPaint.setColor((face == 1 || face == 4) ? 0xFFD93025 : 0xFF1F2937);
        switch (face) {
            case 1:
                canvas.drawCircle(0f, 0f, pr, fxPaint);
                break;
            case 2:
                canvas.drawCircle(-off, -off, pr, fxPaint);
                canvas.drawCircle(off, off, pr, fxPaint);
                break;
            case 3:
                canvas.drawCircle(-off, -off, pr, fxPaint);
                canvas.drawCircle(0f, 0f, pr, fxPaint);
                canvas.drawCircle(off, off, pr, fxPaint);
                break;
            case 4:
                canvas.drawCircle(-off, -off, pr, fxPaint);
                canvas.drawCircle(off, -off, pr, fxPaint);
                canvas.drawCircle(-off, off, pr, fxPaint);
                canvas.drawCircle(off, off, pr, fxPaint);
                break;
            case 5:
                canvas.drawCircle(-off, -off, pr, fxPaint);
                canvas.drawCircle(off, -off, pr, fxPaint);
                canvas.drawCircle(0f, 0f, pr, fxPaint);
                canvas.drawCircle(-off, off, pr, fxPaint);
                canvas.drawCircle(off, off, pr, fxPaint);
                break;
            default:
                canvas.drawCircle(-off, -off, pr, fxPaint);
                canvas.drawCircle(off, -off, pr, fxPaint);
                canvas.drawCircle(-off, 0f, pr, fxPaint);
                canvas.drawCircle(off, 0f, pr, fxPaint);
                canvas.drawCircle(-off, off, pr, fxPaint);
                canvas.drawCircle(off, off, pr, fxPaint);
                break;
        }
    }

    private void drawResultBanner(Canvas canvas, String caption, float centerY, float alpha, int accentColor) {
        int a = clamp((int) (alpha * 255f), 0, 255);
        if (a <= 0) return;
        float fontSize = Math.max(14f, 24f * s);
        fxPaint.setStyle(Paint.Style.FILL);
        fxPaint.setTextAlign(Paint.Align.CENTER);
        fxPaint.setFakeBoldText(true);
        fxPaint.setTextSize(fontSize);
        float maxW = regionW * 0.86f;
        float tw = fxPaint.measureText(caption);
        if (tw > maxW && tw > 0) {
            fontSize *= maxW / tw;
            fxPaint.setTextSize(fontSize);
            tw = fxPaint.measureText(caption);
        }
        float padX = 18f * s;
        float padY = 10f * s;
        float boxH = fontSize + padY * 2f;
        RectF bg = new RectF(cx - tw * 0.5f - padX, centerY - boxH * 0.5f,
                cx + tw * 0.5f + padX, centerY + boxH * 0.5f);
        float radius = 10f * s;
        fxPaint.setColor(0x00141B29 | (clamp((int) (alpha * 220f), 0, 255) << 24));
        canvas.drawRoundRect(bg, radius, radius, fxPaint);
        fxStrokePaint.setColor((accentColor & 0x00FFFFFF) | (clamp((int) (alpha * 230f), 0, 255) << 24));
        fxStrokePaint.setStrokeWidth(Math.max(1.5f, 2f * s));
        canvas.drawRoundRect(bg, radius, radius, fxStrokePaint);
        float baseY = centerY - (fxPaint.ascent() + fxPaint.descent()) / 2f;
        fxPaint.setColor(0x00FFFFFF | (a << 24));
        canvas.drawText(caption, cx, baseY, fxPaint);
    }

    // --- case 7：翻面进入（透视四边形，Matrix.setPolyToPoly 复现 Draw2DImageQuad） ---
    private void drawSummonFlip(Canvas canvas) {
        Bitmap card = card();
        if (card == null) return;
        float y = (float) Math.sin(dif * Math.PI / 180.0) * CARD_VH * s;
        // 底边锚定 cardBottom：dif=90 时顶边 = cardBottom - cardH = cardTop，终态矩形与 cardRect() 重合
        float baseY = cardBottom;
        float spread = (cardH - y) * 0.3f;
        float[] src = {0, 0, card.getWidth(), 0, 0, card.getHeight(), card.getWidth(), card.getHeight()};
        float[] dst = {
                cardLeft - spread, baseY - y,   // 左上
                cardRight + spread, baseY - y,  // 右上
                cardLeft, baseY,                // 左下
                cardRight, baseY                // 右下
        };
        flipMatrix.setPolyToPoly(src, 0, dst, 0, 4);
        canvas.drawBitmap(card, flipMatrix, bmpPaint);
    }

    // --- case 100：猜拳双手势自上下向中央靠拢 ---
    // param 包序对齐 duelclient.cpp MSG_HAND_RES L3989-3992：低 16 位=我方手势（下方往上）、
    // 高 16 位=对方手势（上方往下），均已减 1 成 0..2 图索引；旧命名把两者叫反（高 16 位被
    // 命名为 my），本段渲染器此前无调用点，现由 MSG_HAND_RES(133) 接入，故按语义改名防误读
    private void drawRps(Canvas canvas) {
        int oppIdx = clamp((param >> 16) & 0x3, 0, 2);
        int myIdx = clamp(param & 0x3, 0, 2);
        Bitmap my = skin("f" + (myIdx + 1) + ".jpg");
        Bitmap opp = skin("f" + (oppIdx + 1) + ".jpg");
        float handH = s * 128f;
        float handW = handH * (89f / 128f);
        float left = cx - handW / 2f, right = cx + handW / 2f;
        // 落点对齐 drawing.cpp L1424-1425：高 16 位（对方）画在 y=showcarddif（自上方往下靠拢），
        // 低 16 位（我方）画在 y=540-showcarddif（自下方往上靠拢），与 RPSDialog.playResultAnimation
        // 的「我方上升、对方倒置下降」同一方位约定
        float topY = vOriginY + dif * s;
        float bottomY = vOriginY + (540f - dif) * s;
        if (opp != null)
            canvas.drawBitmap(opp, null, new RectF(left, topY, right, topY + handH), bmpPaint);
        if (my != null)
            canvas.drawBitmap(my, null, new RectF(left, bottomY, right, bottomY + handH), bmpPaint);
    }

    // --- case 101：阶段/胜负文字，淡入→停留→淡出并横向滑入滑出 ---
    private void drawPhaseText(Canvas canvas) {
        String str = text != null ? text : "";
        float alpha, off;
        if (p < 10) {
            alpha = p / 10f;
            off = -(1f - p / 10f) * 0.36f * regionW;
        } else if (p < dif) {
            alpha = 1f;
            off = 0f;
        } else if (p < dif + 10) {
            float t = (p - dif) / 10f;
            alpha = 1f - t;
            off = t * 0.36f * regionW;
        } else {
            alpha = 0f;
            off = 0f;
        }
        int a = clamp((int) (alpha * 255), 0, 255);
        if (a <= 0) return;
        float size = s * 0.09f * V_SPACE_H;   // 阶段文字高度基准 0.09×640，经 s 派生随宽度缩放
        float x = cx + off;
        textPaint.setTextSize(size);
        textPaint.setAlpha(a);
        shadowPaint.setTextSize(size);
        shadowPaint.setAlpha(a);
        float baseline = textCenterY - (textPaint.ascent() + textPaint.descent()) / 2f;
        canvas.drawText(str, x + 2, baseline + 2, shadowPaint);
        canvas.drawText(str, x, baseline, textPaint);

        // 胜利说明（vic_string）：胜负文字下方半透明底框 + 文本（对齐 drawing.cpp L1486-1491）
        if (subText != null && subText.length() > 0
                && (cardCode == SpecEffectOverlay.TEXT_YOU_WIN || cardCode == SpecEffectOverlay.TEXT_YOU_LOSE)) {
            float subSize = s * 0.036f * V_SPACE_H;   // 胜负说明缩小并上移贴近上方主文字
            textPaint.setTextSize(subSize);
            float subW = Math.max(textPaint.measureText(subText) + 24, regionW * 0.2f);
            float subY = baseline + s * 0.066f * V_SPACE_H;
            bmpPaint.setAlpha(a);
            RectF box = new RectF(cx - subW / 2f, subY - subSize, cx + subW / 2f, subY + subSize * 0.6f);
            Paint boxPaint = new Paint();
            boxPaint.setColor(YGOUtil.c(R.color.black_a0));
            boxPaint.setAlpha((int) (a * 0.63f));
            canvas.drawRect(box, boxPaint);
            shadowPaint.setTextSize(subSize);
            canvas.drawText(subText, cx + 1, subY + 1, shadowPaint);
            canvas.drawText(subText, cx, subY, textPaint);
            bmpPaint.setAlpha(255);
        }
    }

    // 整卡显示矩形（case 1/2/3/6）
    private RectF cardRect() {
        return new RectF(cardLeft, cardTop, cardRight, cardBottom);
    }

    // 无效/计数器图标的缩小矩形：对齐 drawing.cpp [660±(130-dif), (141+dif)~(397-dif)]
    private RectF shrinkRect() {
        return new RectF(
                cardLeft + (dif - 30) * s,
                cardTop + (dif - 9) * s,
                cardLeft + (230 - dif) * s,
                cardTop + (247 - dif) * s);
    }

    /**
     * 带 alpha 的皮肤贴图（mask/negated/number/hand）：经 BitmapUtil 按 ARGB_8888 解码保留透明通道，
     * 优先 core skin 目录，回退 assets。
     */
    private Bitmap skin(String name) {
        Bitmap b = skinCache.get(name);
        if (b != null && !b.isRecycled()) return b;
        try {
            b = BitmapUtil.getBitmapFromFile(
                    new File(AppsSettings.get().getCoreSkinPath(), name).getAbsolutePath(), 0, 0);
        } catch (Throwable ignored) {
        }
        if (b == null) {
            b = BitmapUtil.getBitmapFormAssets(getContext(), "data/textures/" + name, 0, 0);
        }
        if (b != null) skinCache.put(name, b);
        return b;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
