package com.qkdream.firecontrolcompat.client;

import com.hooya.stabilizedturret.client.ControllerKeyMappingCompat;
import com.hooya.stabilizedturret.content.controller.RemoteControllerCompat;
import com.qkdream.firecontrolcompat.FireControlLeadSettings;
import com.qkdream.firecontrolcompat.RadarNameState;
import com.qkdream.firecontrolcompat.RadarNameStore;
import com.qkdream.firecontrolcompat.network.LaserCodePayload;
import com.qkdream.firecontrolcompat.network.LeadSettingsPayload;
import com.qkdream.firecontrolcompat.network.RadarNamePayload;
import com.qkdream.firecontrolcompat.network.SonarSelectBindPayload;
import com.qkdream.firecontrolcompat.sonar.SonarSelectInputState;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * This mod's own settings page, opened from the fire control computer's home menu
 * beside the sonar page.
 *
 * <p>These rows used to be injected into the pack's fire-control page. Keeping them
 * there meant living inside a page whose layout, scrolling and scroll bar all belong
 * to somebody else - and every one of those had to be worked around, which is where
 * the gaps, the drifting rows and the short scroll thumb came from. They live here
 * instead: the pack's page is left exactly as its author wrote it, and this one is
 * laid out by a single loop of ours, so a row cannot be out of step with its
 * neighbours.</p>
 */
public class FireControlEyeSettingsScreen extends Screen {

    private static final int PANEL_WIDTH = 330;
    /**
     * Tall enough for the seven rows the page carries, in three titled groups. The rows used to be
     * pitched thirty pixels apart and squeezed to eighteen on a short window, which put a twenty
     * pixel button on an eighteen pixel line - rows overlapped and the sonar rows' text was cut off.
     * One fixed pitch, one fixed button height, and a titled group between the families: the page is
     * the same shape on every window, and no row can sit on its neighbour.
     */
    private static final int PANEL_HEIGHT = 470;
    private static final int CONTENT_LEFT = 18;
    /** Content-space top of the first group. The panel's own header band ends at 29. */
    private static final int CONTENT_TOP = 32;
    /** Row pitch: an eighteen pixel control plus two pixels of air. */
    private static final int STEP = 20;
    /** Control height. Text is nine pixels tall, so it is centred with room to spare. */
    private static final int ROW_HEIGHT = 18;
    /** Height of a group title band. */
    private static final int SECTION_HEIGHT = 10;
    /** Air between two groups. */
    private static final int GROUP_GAP = 3;
    private static final int FIELD_WIDTH = 90;
    /** Width reserved for a row's own label, drawn at the same x as the group titles. */
    private static final int LABEL_WIDTH = 44;

    private static final int OUTLINE = -13357272;
    private static final int BRASS = -4681667;
    private static final int INNER_BORDER = -9017782;
    private static final int BACKGROUND = -858162;
    private static final int HEADER = -9739950;
    private static final int LABEL = -12765137;
    private static final int WHITE = 16777215;
    private static final int DIMMED = -8355712;

    private final Screen parent;
    private final BlockPos controllerPos;
    private final UUID controllerSubLevel;

    private boolean gunLead;
    private boolean verticalLaunch;
    private boolean imageLock;
    /** Cannon family the lead is solved for, and the powder charge of a big cannon shot. */
    private com.qkdream.firecontrolcompat.LeadCannonKind cannonKind =
            com.qkdream.firecontrolcompat.LeadCannonKind.SMALL_CANNON;
    private int bigCharge = 4;
    private net.minecraft.client.gui.components.Button cannonKindWidget;
    /** Set once the family or the charge is touched, so a late answer never overwrites the edit. */
    private boolean leadEdited;
    private boolean launchEdited;
    private boolean nameEdited;
    private String laserCode = "";

    /** Set once the code box is typed in, so an untouched box never clears a stored code. */
    private boolean laserTouched;

    private CompatToggleButton launchButton;
    private EditBox nameBox;
    private EditBox laserBox;
    private CompatToggleButton nameSaveButton;

    /**
     * Which sonar key row is listening for a key press, or null while none is.
     *
     * <p>The two sonar target rows used to be injected into the pack's own binding page as
     * extra input actions. 0.9.4 owns that page's action ids and its per-section tables, so an
     * action of ours either landed under a heading that was not ours or renamed one of the
     * pack's own rows; the injection is gone and these two bindings live here, on this page,
     * with a capture of our own.</p>
     */
    private RemoteControllerCompat.Type sonarCapturing;
    /** 线控·普通 (火控学's {@code Type.NORMAL}). */
    private CompatToggleButton sonarNormalButton;
    /** 线控·高级 (火控学's {@code Type.ADVANCED}). */
    private CompatToggleButton sonarAdvancedButton;
    /** 全键盘线控 (火控学's {@code Type.WIRELESS}, the whole-keyboard channel). */
    private CompatToggleButton sonarWirelessButton;
    /** 无线红石 · 频率 A: the first half of the pair the pick answers to (火控学's First). */
    private CompatToggleButton sonarRedstoneFirstButton;
    /** 无线红石 · 频率 B: the second half of that pair (火控学's Second). */
    private CompatToggleButton sonarRedstoneSecondButton;
    /** Set once the filed sonar keys have been asked for, so a rebuild does not ask again. */
    private boolean sonarRefreshSent;

    /**
     * 雷达开关这一组：哪一行在等按键，以及五个按钮。
     *
     * <p>和声呐那一组是<b>两条独立的路</b>：同一台计算机可以给声呐绑一个键、给雷达开关绑另一个
     * 键，所以分组<b>各自</b>记"谁在等按键"，不能共用一个 {@code capturing} —— 共用会让点开
     * 雷达那一行时声呐那一行也变绿。</p>
     */
    private RemoteControllerCompat.Type radarCapturing;
    /** 线控·普通（雷达开关）。 */
    private CompatToggleButton radarNormalButton;
    /** 线控·高级（雷达开关）。 */
    private CompatToggleButton radarAdvancedButton;
    /** 全键盘遥控器（雷达开关）。 */
    private CompatToggleButton radarKeyboardButton;
    /** 无线红石 · 频率 A（雷达开关）。 */
    private CompatToggleButton radarRedstoneFirstButton;
    /** 无线红石 · 频率 B（雷达开关）。 */
    private CompatToggleButton radarRedstoneSecondButton;
    /** Set once the filed radar-power bindings have been asked for. */
    private boolean radarRefreshSent;

    private int panelLeft;
    private int panelTop;
    private int panelWidth = PANEL_WIDTH;
    private int panelHeight = PANEL_HEIGHT;
    private int scroll;
    /** Row pitch. Fixed: see {@link #STEP}. Every row of every group uses it. */
    private int step = STEP;

    /** Content-space tops of the three group titles, fixed once per layout. */
    private int sectionWeapons;
    private int sectionCallsign;
    private int sectionSonar;
    private int sectionRadar;

    // ---- 电子战分区（4 个 ESM 动作 × 2 行）------------------------------------------------
    private int sectionEsm;

    // ---- 设备绑定分区（计算机 32 格内的数据链/干扰吊舱）------------------------------
    private final java.util.List<CompatToggleButton> podButtons = new java.util.ArrayList<>();
    private int rowEsmDeceiveT;
    private int rowEsmDeceiveA;
    private int rowEsmDeceiveB;
    private int rowEsmSuppressT;
    private int rowEsmSuppressA;
    private int rowEsmSuppressB;
    private int rowEsmSelectT;
    private int rowEsmSelectA;
    private int rowEsmSelectB;
    private int rowEsmBarrageT;
    /** 电子干扰吊舱那一行（声呐风格：一行一个值，只读显示本机绑了哪台吊舱）。 */
    private int rowPodSlot;
    /**
     * ECM 触发源那一组：一个小标题 + 两行（与上面「雷达开关」那一组逐像素同构）。
     *
     * <pre>
     * [ECM 线控普通][ECM 线控高级][ECM 全键盘]
     * [ECM 无线红石·A][ECM 无线红石·B]
     * </pre>
     *
     * <p>控件与交互也和"线控普通/高级/全键盘"一样：点一下进入抓键状态，下一个按下的键就是这个槽
     * 的值；escape/delete/backspace 清空。值来自服务端回显 {@link EcmBindSelectState}。</p>
     */
    private int sectionEcm;
    /** 三列行（普通/高级/全键盘）。 */
    private int rowEcmRemote1;
    /** 两列行（A / B）。 */
    private int rowEcmWireless;
    /** 顺序与 {@code EcmBindSelectState.SLOTS} 一致：A, B, r1, r2, r3。 */
    private final CompatToggleButton[] ecmButtons = new CompatToggleButton[5];
    /** 正在等按键的 ECM 槽（{@code EcmBindSetPayload.SLOT_*}），{@code -1} 表示没有。 */
    private int ecmCapturingSlot = -1;
    /** 打开页面时向服务端要过一次四槽回显。 */
    private boolean ecmRefreshSent;
    private CompatToggleButton podSlotButton;
    private boolean podSlotRefreshSent;
    private int rowEsmBarrageA;
    private int rowEsmBarrageB;

    /** 正在等按键的 ESM 动作（与 {@link #esmCapturing} 一起表示"哪一条动作的哪一条通道"）。 */
    private com.qkdream.firecontrolcompat.esm.BindAction esmCapturingAction;
    private RemoteControllerCompat.Type esmCapturing;

    /** 每个动作的 3 个按键按钮（普通/高级/全键盘）与 2 个频点按钮（A/B）。 */
    private final java.util.Map<com.qkdream.firecontrolcompat.esm.BindAction, CompatToggleButton[]>
            esmKeyButtons = new java.util.HashMap<>();
    private final java.util.Map<com.qkdream.firecontrolcompat.esm.BindAction, CompatToggleButton[]>
            esmFreqButtons = new java.util.HashMap<>();

    /** 本次打开页面是否已经问过服务端（避免每次滚动重建都发四条包）。 */
    private boolean esmRefreshSent;

    /** 页面要画的那四个动作，顺序即屏幕上的顺序。 */
    private static final com.qkdream.firecontrolcompat.esm.BindAction[] ESM_ACTIONS = {
            com.qkdream.firecontrolcompat.esm.BindAction.ESM_DECEIVE,

            com.qkdream.firecontrolcompat.esm.BindAction.ESM_BARRAGE
    };

    /** Content-space tops of the nine control rows, fixed once per layout. */
    private int rowLead;
    private int rowBeam;
    private int rowName;
    private int rowLaser;
    private int rowSonarA;
    private int rowSonarB;
    private int rowRadarA;
    private int rowRadarB;

    /**
     * Room the footer row needs below the last content row, and the footer button's own height.
     *
     * <p>These two numbers are what the old layout got wrong: the footer was placed by one formula
     * and the page height by another, and the second one - a {@code Math.max} against the sonar rows
     * - put the footer ten pixels lower than the height calculation believed.
     * {@code eye-rows built … footerIn=false} was that, and the footer was drawn past the panel's
     * bottom border. One constant pair, used by every place that measures the page, is the fix.</p>
     *
     * <p>The room is the hint line <b>plus</b> its two gaps, and it is not a guess: the hint used to
     * be drawn at {@code footerRow - 12} while only four pixels were reserved, so on the reported
     * window it landed <em>inside</em> the sonar row - the bottom line of text sat on the sonar
     * buttons and read as overlapping the done/cancel pair. 面包学's own controller page draws its
     * footer the other way round (the buttons are pinned to {@code viewport.bottom - 32} and the
     * scrollable rows stop above them), which is what this band reproduces: buttons last, hint above
     * them, content above the hint.</p>
     */
    private static final int FOOTER_HINT_GAP = 2;

    /** One nine-pixel text line. */
    private static final int HINT_HEIGHT = 9;

    /** Air between the hint's last text line and the done/cancel buttons. */
    private static final int HINT_FOOTER_GAP = 3;

    private static final int FOOTER_ROOM = FOOTER_HINT_GAP + HINT_HEIGHT + HINT_FOOTER_GAP;

    private static final int FOOTER_HEIGHT = 22;

    /** Set while the page's own scroll bar is being dragged. */
    private boolean barDragging;

    /**
     * Content-space top of the footer row, fixed once per layout by {@link #init()}.
     *
     * <p>Layout, the drawn hint text, the scroll range and the footer's own position all read this
     * one number, so the footer cannot be measured with one formula and drawn with another.</p>
     */
    private int footerRowTop;

    /**
     * The call sign as typed on this page, kept across the layout being rebuilt.
     *
     * <p>Scrolling rebuilds the page's widgets - that is how a scrolled row is moved - and a rebuilt
     * {@code EditBox} is a new box with the value it was built with. Reading the file again on every
     * rebuild would therefore throw away a name that had been typed but not yet saved, three wheel
     * notches into typing it.</p>
     */
    private String pendingName;

    public FireControlEyeSettingsScreen(Screen parent, BlockPos controllerPos, UUID controllerSubLevel) {
        super(Component.translatable("gui.firecontrolcompat.eye_settings"));
        this.parent = parent;
        this.controllerPos = controllerPos;
        this.controllerSubLevel = controllerSubLevel;
        this.gunLead = FireControlLeadSettings.gunLeadEnabled();
        this.verticalLaunch = FireControlLeadSettings.beamVerticalLaunch();
        this.imageLock = FireControlLeadSettings.imageLockEnabled();
        this.cannonKind = FireControlLeadSettings.leadCannonKind();
        this.bigCharge = FireControlLeadSettings.bigCannonCharge();
    }

    @Override
    protected void init() {
        // Logged first, before anything on this page can throw: the line below is the
        // one that says whether this page was built at all. It used to sit after the
        // row layout, so a page that failed half way through left no trace and looked
        // exactly like a page nobody had opened.
        com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                "[firecontrolcompat] eye-page init entered pos={} sub={} window={}x{} scroll={}",
                this.controllerPos, this.controllerSubLevel, this.width, this.height, this.scroll);
        this.panelWidth = Math.min(PANEL_WIDTH, Math.max(160, this.width - 20));
        this.panelHeight = Math.min(PANEL_HEIGHT, Math.max(120, this.height - 20));
        this.panelLeft = Math.max(0, (this.width - this.panelWidth) / 2);
        this.panelTop = Math.max(2, (this.height - this.panelHeight) / 2);
        this.step = STEP;

        // ---- layout, in content coordinates, before a single widget exists -------------------
        //
        // Three titled groups instead of one long ladder: 武器与提前量 (what the sight solves),
        // 呼叫与编码 (the two fields that identify this computer) and 声呐绑定 (the four channels the
        // sonar pick answers to). The gap and the title are what stop the four sonar buttons from
        // reading as a fifth row of the lead settings.
        int y = CONTENT_TOP;
        this.sectionWeapons = y;
        y += SECTION_HEIGHT;
        // 1.80: the lead row ("提前量 开/关" / "提前量 小炮" / "装药") is gone - the pack owns
        // lead time now. The vertical-launch row takes the free line.
        this.rowBeam = y;
        y += this.step;
        y += GROUP_GAP;
        this.sectionCallsign = y;
        y += SECTION_HEIGHT;
        this.rowName = y;
        y += this.step;
        this.rowLaser = y;
        y += this.step;
        y += GROUP_GAP;
        this.sectionSonar = y;
        y += SECTION_HEIGHT;
        this.rowSonarA = y;
        y += this.step;
        this.rowSonarB = y;
        y += this.step;
        y += GROUP_GAP;
        // 第四组：雷达开关。和声呐绑定同一套四通道语汇（线控普通 / 线控高级 / 全键盘 / 无线
        // 红石），但是<b>另一条动作</b>：绑给声呐的键不会顺带拨雷达，反过来也一样。
        this.sectionRadar = y;
        y += SECTION_HEIGHT;
        this.rowRadarA = y;
        y += this.step;
        this.rowRadarB = y;
        y += this.step;
        y += GROUP_GAP;
        // 第五组：电子战。四条 ESM 动作，每条两行，按钮语汇与上面两组完全一致（A 行三条通道、
        // B 行两个频点）。这些行读的是 {@code EsmBindState}（服务端 S2C 回显），不是本地状态。
        this.sectionEsm = y;
        y += SECTION_HEIGHT;
        this.rowEsmDeceiveT = y;
        y += this.step;
        this.rowEsmDeceiveA = y;
        y += this.step;
        this.rowEsmDeceiveB = y;
        y += this.step;
        this.rowEsmBarrageT = y;
        y += this.step;
        this.rowEsmBarrageA = y;
        y += this.step;
        this.rowEsmBarrageB = y;
        y += this.step;
        // 声呐风格的一行：电子干扰吊舱。一个按钮，点一下在 32 格内候选之间循环，ESC/退格清空。
        this.rowPodSlot = y;
        y += this.step;
        // ECM 触发源：标题 + 两行，排版与上面「雷达开关」那一组<b>逐像素同构</b>
        // （A 行三列：普通/高级/全键盘；B 行两列：无线红石 + 空位），控件也用同一套，
        // 所以看上去只是"又多了一组同样的行"。四个槽存在 EcmBind 里，与雷达开关完全独立。
        this.sectionEcm = y;
        y += SECTION_HEIGHT;
        this.rowEcmRemote1 = y;          // 三列行
        y += this.step;
        this.rowEcmWireless = y;         // 两列行（左：无线红石；右侧留空）
        y += this.step;

        // The footer starts under the last row's own height, not under the next row's pitch: the
        // two pixels of air between rows belong to the rows, and the footer band is measured from
        // the bottom edge of the last control (see FOOTER_ROOM).
        this.footerRowTop = y + ROW_HEIGHT + FOOTER_ROOM;

        // The scroll position is kept across a rebuild - scrolling IS a rebuild - and clamped
        // against the page measured just now. It used to be zeroed here, which is why the wheel and
        // the bar drew a page that never moved: every notch scrolled and then threw the scroll away
        // one statement later.
        this.scroll = Math.max(0, Math.min(this.scroll, this.maxScroll()));

        int left = this.panelLeft + CONTENT_LEFT;
        // Two controls share a line here (vertical launch and the image lock).
        int halfWidth = Math.max(48, (this.compat$fullWidth() - 6) / 2);

        // The two lead values belong to the computer this page was opened from, so they are
        // taken from the answer that computer sent when it was opened - not from the mod's
        // global defaults, which are only the fallback while a computer has never been set.
        this.compat$adoptControllerLead();
        com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                "[firecontrolcompat] lead-open pos={} sub={} kind={} charge={} panelTop={} panelHeight={} footerTop={}",
                this.controllerPos, this.controllerSubLevel, this.cannonKind, this.bigCharge,
                this.panelTop, this.panelHeight, this.compat$footerTop());

        int beamRowY = this.cy(this.rowBeam);
        this.launchButton = this.compat$toggle(
                left, beamRowY, halfWidth, on -> this.compat$launchText(on),
                this.verticalLaunch, on -> {
                    this.verticalLaunch = on;
                    this.launchEdited = true;
                    // The mode is filed per computer: the beam-riding round reads it from the
                    // rig that fired it, so two mounts can launch differently.
                    if (this.controllerPos != null) {
                        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                                new com.qkdream.firecontrolcompat.network.BeamLaunchModePayload(
                                        this.controllerPos, this.controllerSubLevel, on));
                    }
                });
        this.addRenderableWidget(this.launchButton);

        this.addRenderableWidget(this.compat$toggle(
                left + halfWidth + 6, beamRowY, halfWidth, "gui.firecontrolcompat.ir_image_lock",
                this.imageLock, on -> this.imageLock = on));

        // The call sign shares its row with its label and the save button; the laser code shares its
        // row with its own label. Both labels are drawn at the row's own line (see render), four
        // characters wide, so the fields can start at a constant offset and every row lines up.
        int nameRowY = this.cy(this.rowName);
        int nameBoxX = left + LABEL_WIDTH;
        int saveWidth = 56;
        int nameBoxWidth = Math.max(60,
                this.panelWidth - CONTENT_LEFT * 2 - LABEL_WIDTH - saveWidth - 6);
        this.nameBox = new EditBox(this.font, nameBoxX, nameRowY,
                nameBoxWidth, ROW_HEIGHT, Component.literal(""));
        this.nameBox.setMaxLength(RadarNameStore.MAX_NAME_LENGTH);
        this.nameBox.setHint(Component.literal("最多4字符"));
        this.nameBox.setValue(this.compat$nameValue());
        this.nameBox.setResponder(value -> {
            this.pendingName = value;
            if (this.nameBox != null && this.nameBox.isFocused()) {
                this.nameEdited = true;
                this.compat$resetNameButton();
            }
        });
        this.addRenderableWidget(this.nameBox);
        this.nameSaveButton = new CompatToggleButton(
                nameBoxX + nameBoxWidth + 6, nameRowY, saveWidth, ROW_HEIGHT,
                Component.translatable("gui.firecontrolcompat.save_name"),
                button -> this.compat$saveName());
        this.addRenderableWidget(this.nameSaveButton);

        this.laserBox = new EditBox(this.font, nameBoxX, this.cy(this.rowLaser), FIELD_WIDTH, ROW_HEIGHT,
                Component.translatable("gui.firecontrolcompat.laser_code"));
        this.laserBox.setMaxLength(4);
        this.laserBox.setHint(Component.translatable("gui.firecontrolcompat.laser_code_hint"));
        this.laserBox.setValue(this.laserCode);
        this.laserBox.setResponder(value -> {
            if (!value.isEmpty() && !value.chars().allMatch(Character::isDigit)) {
                this.laserBox.setValue(value.replaceAll("[^0-9]", ""));
                return;
            }
            this.laserCode = value;
            this.laserTouched = true;
        });
        this.addRenderableWidget(this.laserBox);

        // The sonar pick is ONE action - "cycle the sonar target" - and it answers to all four of
        // the exchange channels the pack itself offers: the wireless redstone frequency pair, the
        // ordinary drive-by-wire controller, the advanced one, and the full-keyboard wireless
        // controller. The two rows this page used to carry (声呐目标 A / 声呐目标 B) were the same
        // action twice - both ended in the same SonarLock.select, which already steps to the next
        // contact on every press - which is why a crew read two rows and asked why there were two
        // keys for one job. They are one group now, two per line: three buttons on one line left
        // each of them ninety pixels wide and the longest of them clipped.
        //
        // All of these widgets are laid out in content coordinates first and added last, after
        // every other row on the page: a widget added later draws on top of the ones added before
        // it, so adding them last is what makes sure nothing on this page can ever cover them.
        int sonarHalf = Math.max(90, (this.panelWidth - CONTENT_LEFT * 2 - 6) / 2);
        int sonarThird = Math.max(60, (this.panelWidth - CONTENT_LEFT * 2 - 12) / 3);
        int sonarLine1 = this.cy(this.rowSonarA);
        int sonarLine2 = this.cy(this.rowSonarB);
        // Pinned, not scrolled: the done and cancel keys stay inside the panel on every window.
        int footerTop = this.panelTop + this.compat$pinnedFooterRow();
        int panelBottom = this.panelTop + this.panelHeight - 7;
        this.sonarNormalButton = this.addRenderableWidget(new CompatToggleButton(
                left, sonarLine1, sonarThird, ROW_HEIGHT, this.compat$sonarText(RemoteControllerCompat.Type.NORMAL),
                button -> this.compat$captureSonarKey(RemoteControllerCompat.Type.NORMAL)));
        this.sonarAdvancedButton = this.addRenderableWidget(new CompatToggleButton(
                left + sonarThird + 6, sonarLine1, sonarThird, ROW_HEIGHT,
                this.compat$sonarText(RemoteControllerCompat.Type.ADVANCED),
                button -> this.compat$captureSonarKey(RemoteControllerCompat.Type.ADVANCED)));
        this.sonarWirelessButton = this.addRenderableWidget(new CompatToggleButton(
                left + (sonarThird + 6) * 2, sonarLine1, sonarThird, ROW_HEIGHT,
                this.compat$sonarText(RemoteControllerCompat.Type.WIRELESS),
                button -> this.compat$captureSonarKey(RemoteControllerCompat.Type.WIRELESS)));
        // The wireless redstone row is 火控学's own shape, not a rule of ours: a receiver answers to
        // a pair of frequencies, the operator files them one half at a time from the item in hand,
        // and an empty hand clears that half. Two buttons, A and B - the pack's own input page has
        // exactly these two frequency slots per action, printed as "频率 A: <item>" / "频率 B: …".
        this.sonarRedstoneFirstButton = this.addRenderableWidget(new CompatToggleButton(
                left, sonarLine2, sonarHalf, ROW_HEIGHT, this.compat$sonarFrequencyText(true),
                button -> this.compat$bindSonarRedstone(true)));
        this.sonarRedstoneSecondButton = this.addRenderableWidget(new CompatToggleButton(
                left + sonarHalf + 6, sonarLine2, sonarHalf, ROW_HEIGHT, this.compat$sonarFrequencyText(false),
                button -> this.compat$bindSonarRedstone(false)));
        // 雷达开关：和上面声呐那一组同样的排布、同样的四通道，只是动作不同。加在最后，
        // 所以它画在所有更早加的控件之上（这条页面靠"最后加=画在最上"保证不互相压住）。
        int radarLine1 = this.cy(this.rowRadarA);
        int radarLine2 = this.cy(this.rowRadarB);
        this.radarNormalButton = this.addRenderableWidget(new CompatToggleButton(
                left, radarLine1, sonarThird, ROW_HEIGHT,
                this.compat$radarText(RemoteControllerCompat.Type.NORMAL),
                button -> this.compat$captureRadarKey(RemoteControllerCompat.Type.NORMAL)));
        this.radarAdvancedButton = this.addRenderableWidget(new CompatToggleButton(
                left + sonarThird + 6, radarLine1, sonarThird, ROW_HEIGHT,
                this.compat$radarText(RemoteControllerCompat.Type.ADVANCED),
                button -> this.compat$captureRadarKey(RemoteControllerCompat.Type.ADVANCED)));
        this.radarKeyboardButton = this.addRenderableWidget(new CompatToggleButton(
                left + (sonarThird + 6) * 2, radarLine1, sonarThird, ROW_HEIGHT,
                this.compat$radarText(RemoteControllerCompat.Type.WIRELESS),
                button -> this.compat$captureRadarKey(RemoteControllerCompat.Type.WIRELESS)));
        this.radarRedstoneFirstButton = this.addRenderableWidget(new CompatToggleButton(
                left, radarLine2, sonarHalf, ROW_HEIGHT, this.compat$radarFrequencyText(true),
                button -> this.compat$bindRadarRedstone(true)));
        this.radarRedstoneSecondButton = this.addRenderableWidget(new CompatToggleButton(
                left + sonarHalf + 6, radarLine2, sonarHalf, ROW_HEIGHT,
                this.compat$radarFrequencyText(false),
                button -> this.compat$bindRadarRedstone(false)));
        // 电子战分区：4 个动作 × 2 行，排布与雷达开关那一组逐像素同构（A 行三等分、B 行两等分）。
        for (com.qkdream.firecontrolcompat.esm.BindAction action : ESM_ACTIONS) {
            int lineA = this.cy(this.compat$esmRowA(action));
            int lineB = this.cy(this.compat$esmRowB(action));
            CompatToggleButton[] keys = new CompatToggleButton[3];
            keys[0] = this.addRenderableWidget(new CompatToggleButton(
                    left, lineA, sonarThird, ROW_HEIGHT,
                    this.compat$esmText(action, RemoteControllerCompat.Type.NORMAL),
                    button -> this.compat$captureEsmKey(action, RemoteControllerCompat.Type.NORMAL)));
            keys[1] = this.addRenderableWidget(new CompatToggleButton(
                    left + sonarThird + 6, lineA, sonarThird, ROW_HEIGHT,
                    this.compat$esmText(action, RemoteControllerCompat.Type.ADVANCED),
                    button -> this.compat$captureEsmKey(action, RemoteControllerCompat.Type.ADVANCED)));
            keys[2] = this.addRenderableWidget(new CompatToggleButton(
                    left + (sonarThird + 6) * 2, lineA, sonarThird, ROW_HEIGHT,
                    this.compat$esmText(action, RemoteControllerCompat.Type.WIRELESS),
                    button -> this.compat$captureEsmKey(action, RemoteControllerCompat.Type.WIRELESS)));
            this.esmKeyButtons.put(action, keys);
            CompatToggleButton[] freqs = new CompatToggleButton[2];
            freqs[0] = this.addRenderableWidget(new CompatToggleButton(
                    left, lineB, sonarHalf, ROW_HEIGHT, this.compat$esmFrequencyText(action, true),
                    button -> this.compat$bindEsmRedstone(action, true)));
            freqs[1] = this.addRenderableWidget(new CompatToggleButton(
                    left + sonarHalf + 6, lineB, sonarHalf, ROW_HEIGHT,
                    this.compat$esmFrequencyText(action, false),
                    button -> this.compat$bindEsmRedstone(action, false)));
            this.esmFreqButtons.put(action, freqs);
        }

        this.podSlotButton = this.addRenderableWidget(new CompatToggleButton(
                left, this.cy(this.rowPodSlot), sonarThird * 3 + 12, ROW_HEIGHT,
                this.compat$podSlotText(),
                button -> {
                    // 只读展示：绑吊舱走扳手手势（右键吊舱），这一行不再改它。
                }));
        // ECM 触发源：排版与上面「雷达开关」那一组逐像素同构 ——
        //   三列行：[线控普通][线控高级][全键盘]
        //   两列行：[无线红石·A][无线红石·B]
        // 控件也还是同一套，所以看不出是后加的；交互同样是"点一下再按键"。
        int ecmLine1 = this.cy(this.rowEcmRemote1);
        int ecmLine2 = this.cy(this.rowEcmWireless);
        int[] ecmSlots = {com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE1,
                com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE2,
                com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE3};
        for (int index = 0; index < ecmSlots.length; index++) {
            final int slot = ecmSlots[index];
            int x = left + (sonarThird + 6) * index;
            // 三列行占 ecmButtons[2..4]（与 SLOTS 顺序 A,B,r1,r2,r3 对齐）。
            this.ecmButtons[index + 2] = this.addRenderableWidget(new CompatToggleButton(
                    x, ecmLine1, sonarThird, ROW_HEIGHT,
                    this.compat$ecmText(slot), button -> this.compat$captureEcmSlot(slot)));
        }
        int[] ecmWireless = {com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_WIRELESS_A,
                com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_WIRELESS_B};
        for (int index = 0; index < ecmWireless.length; index++) {
            final int slot = ecmWireless[index];
            this.ecmButtons[index] = this.addRenderableWidget(new CompatToggleButton(
                    left + (sonarHalf + 6) * index, ecmLine2, sonarHalf, ROW_HEIGHT,
                    this.compat$ecmText(slot), button -> this.compat$captureEcmSlot(slot)));
        }
        if (!this.ecmRefreshSent && this.controllerPos != null) {
            this.ecmRefreshSent = true;
            this.compat$requestEcmSync();
        }
        // 右半边有意留空：与「无线红石 A / 无线红石 B」那两列同一条线，视觉上是同一种成对行。
        if (!this.ecmRefreshSent && this.controllerPos != null) {
            this.ecmRefreshSent = true;
            this.compat$requestEcmSync();
        }
        if (!this.podSlotRefreshSent && this.controllerPos != null) {
            this.podSlotRefreshSent = true;
            try {
                PacketDistributor.sendToServer(com.qkdream.firecontrolcompat.network.PodSlotRequestPayload
                        .refresh(this.controllerPos, this.controllerSubLevel));
            } catch (Throwable ignored) {
                // 拉不到就显示"无"
            }
        }
        this.compat$refreshEsmKeys();        if (!this.esmRefreshSent) {
            // 打开页面问一次服务端：四条动作各自的五样值（各一条只读槽位的 EsmBindPayload）。
            this.esmRefreshSent = true;
            this.compat$requestEsmSync();
        }
        // 电子战区自己的布局自检：每行都在面板里、且不压住 done/cancel。
        int esmPanelBottom = this.panelTop + this.panelHeight;
        int esmLastRow = Math.max(this.cy(this.rowEsmBarrageB), Math.max(this.cy(this.rowEsmSelectB),
                Math.max(this.cy(this.rowEsmSuppressB), this.cy(this.rowEsmDeceiveB)))) + ROW_HEIGHT;
        for (String[] row : new String[][] {
                {"deceive-title", String.valueOf(this.rowEsmDeceiveT)},
                {"deceive-a", String.valueOf(this.rowEsmDeceiveA)},
                {"deceive-b", String.valueOf(this.rowEsmDeceiveB)},
                {"suppress-title", String.valueOf(this.rowEsmSuppressT)},
                {"suppress-a", String.valueOf(this.rowEsmSuppressA)},
                {"suppress-b", String.valueOf(this.rowEsmSuppressB)},
                {"select-title", String.valueOf(this.rowEsmSelectT)},
                {"select-a", String.valueOf(this.rowEsmSelectA)},
                {"select-b", String.valueOf(this.rowEsmSelectB)},
                {"barrage-title", String.valueOf(this.rowEsmBarrageT)},
                {"barrage-a", String.valueOf(this.rowEsmBarrageA)},
                {"barrage-b", String.valueOf(this.rowEsmBarrageB)}}) {
            int content = Integer.parseInt(row[1]);
            int screenY = this.cy(content);
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "eye-esm-pos row={} y={} scrolled={} inPanel={}", row[0], screenY,
                    this.scroll, screenY >= this.panelTop + 29 && screenY + ROW_HEIGHT <= this.panelTop + this.panelHeight);
        }
        com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                "[firecontrolcompat] eye-esm-rows section={} rows={},{},{},{},{},{},{},{}"
                        + " firstIn={} lastIn={} footerClear={} panelBottom={}",
                this.sectionEsm,
                this.cy(this.rowEsmDeceiveA), this.cy(this.rowEsmDeceiveB),
                this.cy(this.rowEsmSuppressA), this.cy(this.rowEsmSuppressB),
                this.cy(this.rowEsmSelectA), this.cy(this.rowEsmSelectB),
                this.cy(this.rowEsmBarrageA), this.cy(this.rowEsmBarrageB),
                this.cy(this.rowEsmDeceiveA) >= this.panelTop + 29,
                esmLastRow <= esmPanelBottom,
                esmLastRow <= footerTop,
                esmPanelBottom);        this.addRenderableWidget(new CompatToggleButton(
                left, footerTop, 140, 20,
                Component.translatable("gui.done"),
                button -> this.compat$saveAndClose()));
        this.addRenderableWidget(new CompatToggleButton(
                this.panelLeft + this.panelWidth - CONTENT_LEFT - 140, footerTop, 140, 20,
                Component.translatable("gui.cancel"),
                button -> this.compat$close()));
        this.compat$refreshSonarKeys();
        this.compat$refreshRadarKeys();
        int hintTop = this.panelTop + this.compat$pinnedFooterRow() - HINT_FOOTER_GAP - this.font.lineHeight;
        com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                "[firecontrolcompat] eye-rows built sections={},{},{},{} rows={},{},{},{},{},{},{},{}"
                        + " sonarLine1={} sonarLine2={} radarLine1={} radarLine2={} footer={} hint={}"
                        + " hintTop={} hintBottom={} lastRowBottom={} panelTop={} panelHeight={} scroll={}"
                        + " step={} contentHeight={} visible={} maxScroll={}"
                        + " line1in={} line2in={} radar1in={} radar2in={} footerIn={} hintClear={} bar={}",
                this.sectionWeapons, this.sectionCallsign, this.sectionSonar, this.sectionRadar,
                this.rowLead, this.rowBeam, this.rowName, this.rowLaser, this.rowSonarA, this.rowSonarB,
                this.rowRadarA, this.rowRadarB,
                sonarLine1, sonarLine2, radarLine1, radarLine2, footerTop,
                this.compat$pinnedFooterRow(), hintTop, hintTop + HINT_HEIGHT,
                Math.max(Math.max(sonarLine1, sonarLine2), Math.max(radarLine1, radarLine2)) + ROW_HEIGHT,
                this.panelTop, this.panelHeight, this.scroll, this.step, this.contentHeight(),
                this.visibleContentBottom(), this.maxScroll(),
                sonarLine1 >= this.panelTop + 29 && sonarLine1 + ROW_HEIGHT <= panelBottom,
                sonarLine2 >= this.panelTop + 29 && sonarLine2 + ROW_HEIGHT <= panelBottom,
                radarLine1 >= this.panelTop + 29 && radarLine1 + ROW_HEIGHT <= panelBottom,
                radarLine2 >= this.panelTop + 29 && radarLine2 + ROW_HEIGHT <= panelBottom,
                footerTop >= this.panelTop + 29 && footerTop + 20 <= panelBottom,
                // The one question the reported page answered "no" to: the hint's own band must sit
                // between the last row and the done/cancel keys, overlapping neither.
                hintTop >= Math.max(Math.max(sonarLine1, sonarLine2), Math.max(radarLine1, radarLine2))
                        + ROW_HEIGHT
                        && hintTop + HINT_HEIGHT <= footerTop,
                this.maxScroll() > 0);
        if (this.controllerPos != null && !this.sonarRefreshSent) {
            // Ask the server what this computer already answers to, so the rows come up with the
            // filed keys instead of empty ones: the file lives on the server, and the page only
            // ever draws what it was told. Sent once - the layout is rebuilt on every wheel notch,
            // and a refresh request per notch would be a packet per notch.
            this.sonarRefreshSent = true;
            PacketDistributor.sendToServer(new SonarSelectBindPayload(
                    this.controllerPos, this.controllerSubLevel, SonarSelectBindPayload.SLOT_REFRESH, ""));
        }
        if (this.controllerPos != null && !this.radarRefreshSent) {
            // 雷达开关那一组同样只问一次：布局每滚一格就重建，每次重建都问一遍就是每格一个包。
            this.radarRefreshSent = true;
            PacketDistributor.sendToServer(new com.qkdream.firecontrolcompat.network.RadarPowerBindPayload(
                    this.controllerPos, this.controllerSubLevel,
                    com.qkdream.firecontrolcompat.network.RadarPowerBindPayload.SLOT_REFRESH, ""));
        }
    }

    // ------------------------------------------------------------------ saving

    /**
     * Files the lead pair with the computer at once, without waiting for the done key.
     *
     * <p>The two controls of the lead row save themselves as they are clicked. A settings page
     * whose only way to keep a value is its done key loses the value to an escape press, and a
     * done key that a small window pushes off the bottom edge loses it just as quietly - both
     * were seen in the field, and both look exactly like "the setting does not stay".</p>
     */
    private void compat$saveLead(String reason) {
        if (this.controllerPos == null) {
            FireControlLeadSettings.applyLeadTarget(this.cannonKind, this.bigCharge);
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] lead-save client source=global-fallback (no controller) reason={} kind={} charge={}",
                    reason, this.cannonKind, this.bigCharge);
            return;
        }
        com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                "[firecontrolcompat] lead-save client send reason={} pos={} sub={} kind={} charge={}",
                reason, this.controllerPos, this.controllerSubLevel, this.cannonKind, this.bigCharge);
        PacketDistributor.sendToServer(new com.qkdream.firecontrolcompat.network.ControllerLeadPayload(
                this.controllerPos, this.controllerSubLevel, this.cannonKind.name(), this.bigCharge));
    }
    private void compat$saveAndClose() {
        // The proximity row is gone from this page. The payload still carries the field,
        // so it is pinned to its legacy default and the wire shape does not change.
        double range = FireControlLeadSettings.beamProximityRange();
        // The torpedo values belong to the sonar page, so the stored ones are carried
        // through untouched here.
        if (this.controllerPos == null) {
            // No computer to file them under: this page was opened on its own, so the
            // mod-level default is all there is. It is written only when there is no
            // computer at all, never as a substitute for one.
            FireControlLeadSettings.applyLeadTarget(this.cannonKind, this.bigCharge);
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] lead-save client source=global-fallback (no controller) kind={} charge={}",
                    this.cannonKind, this.bigCharge);
        } else {
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] lead-save client send pos={} sub={} kind={} charge={}",
                    this.controllerPos, this.controllerSubLevel, this.cannonKind, this.bigCharge);
        }
        FireControlLeadSettings.apply(
                this.gunLead, this.verticalLaunch, range, false, 0.0D, this.imageLock,
                FireControlLeadSettings.torpedoHoldDepth(),
                FireControlLeadSettings.torpedoDepth(),
                FireControlLeadSettings.torpedoActivationDistance());
        PacketDistributor.sendToServer(new LeadSettingsPayload(
                this.gunLead, this.verticalLaunch, range, false, 0.0D, this.imageLock,
                FireControlLeadSettings.torpedoHoldDepth(),
                FireControlLeadSettings.torpedoDepth(),
                FireControlLeadSettings.torpedoActivationDistance()));
        if (this.controllerPos != null) {
            // The family and the charge are written onto the computer this page was opened
            // from, so two computers keep two different guns in sight. This repeats what the
            // two lead controls already sent on their own click; it is here so a page left
            // untouched, or one whose clicks arrived before the server knew the computer, is
            // still filed by the done key.
            this.compat$saveLead("done");
        }
        if (this.controllerPos != null) {
            PacketDistributor.sendToServer(new RadarNamePayload(
                    this.controllerPos, this.controllerSubLevel,
                    this.nameBox == null ? "" : this.nameBox.getValue()));
            if (!this.laserTouched) {
                // Nothing typed: the computer keeps whatever code it already had.
                this.compat$close();
                return;
            }
            int code = 0;
            String text = this.laserBox == null ? this.laserCode : this.laserBox.getValue().trim();
            if (text != null && !text.isEmpty()) {
                try {
                    code = Math.max(0, Math.min(9999, Integer.parseInt(text)));
                } catch (NumberFormatException ignored) {
                    code = 0;
                }
            }
            PacketDistributor.sendToServer(new LaserCodePayload(
                    this.controllerPos, this.controllerSubLevel, code));
        }
        this.compat$close();
    }

    /** Sends the call sign at once, without leaving the page. */
    private void compat$saveName() {
        String name = this.nameBox == null ? "" : this.nameBox.getValue().trim();
        this.pendingName = name;
        if (this.controllerPos != null) {
            PacketDistributor.sendToServer(
                    new RadarNamePayload(this.controllerPos, this.controllerSubLevel, name));
        }
        RadarNameState.applyScreenName(name);
        if (this.nameBox != null && !name.equals(this.nameBox.getValue())) {
            this.nameBox.setValue(name);
        }
        this.nameEdited = false;
        if (this.nameSaveButton != null) {
            this.nameSaveButton.setMessage(Component.translatable("gui.firecontrolcompat.save_name_done"));
            this.nameSaveButton.setTone(CompatToggleButton.Tone.GREEN);
        }
    }

    private void compat$resetNameButton() {
        if (this.nameSaveButton == null) {
            return;
        }
        this.nameSaveButton.setMessage(Component.translatable("gui.firecontrolcompat.save_name"));
        this.nameSaveButton.setTone(CompatToggleButton.Tone.NORMAL);
    }

    private void compat$close() {
        com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                "[firecontrolcompat] lead-close pos={} kind={} charge={} edited={}",
                this.controllerPos, this.cannonKind, this.bigCharge, this.leadEdited);
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.setScreen(this.parent);
    }

    @Override
    public void onClose() {
        // Leaving with escape keeps what was typed, without sending a save.
        this.compat$close();
    }

    // ------------------------------------------------------------------ layout

    /**
     * A row toggle. The label is built from its state rather than assembled by adding a
     * word on the end: the pack's own wording is {@code "…: %s"}, so the on/off word has
     * to be handed to the translation as its argument - appending it left a literal
     * {@code %s} on screen next to a second on/off word.
     */
    private CompatToggleButton compat$toggle(
            int x, int y, String key, boolean initial, java.util.function.Consumer<Boolean> sink) {
        return this.compat$toggle(x, y, this.compat$fullWidth(), key, initial, sink);
    }

    private CompatToggleButton compat$toggle(int x, int y, int width, String key,
            boolean initial, java.util.function.Consumer<Boolean> sink) {
        return this.compat$toggle(x, y, width,
                on -> Component.translatable(key, Component.translatable(on ? "options.on" : "options.off")),
                initial, sink);
    }

    private CompatToggleButton compat$toggle(
            int x, int y, java.util.function.Function<Boolean, Component> label,
            boolean initial, java.util.function.Consumer<Boolean> sink) {
        return this.compat$toggle(x, y, this.compat$fullWidth(), label, initial, sink);
    }

    private CompatToggleButton compat$toggle(int x, int y, int width,
            java.util.function.Function<Boolean, Component> label,
            boolean initial, java.util.function.Consumer<Boolean> sink) {
        boolean[] state = {initial};
        CompatToggleButton button = new CompatToggleButton(
                x, y, width, ROW_HEIGHT,
                label.apply(initial),
                pressed -> {
                    state[0] = !state[0];
                    sink.accept(state[0]);
                    pressed.setMessage(label.apply(state[0]));
                    ((CompatToggleButton) pressed)
                            .setTone(state[0] ? CompatToggleButton.Tone.GREEN : CompatToggleButton.Tone.NORMAL);
                });
        button.setTone(initial ? CompatToggleButton.Tone.GREEN : CompatToggleButton.Tone.NORMAL);
        return button;
    }

    /** Width of a control that owns a whole line. */
    private int compat$fullWidth() {
        return this.panelWidth - CONTENT_LEFT * 2;
    }

    /** The launch mode row shows the mode itself; it is a choice, not an on/off switch. */
    private Component compat$launchText(boolean vertical) {
        return Component.translatable(
                "gui.firecontrolcompat.beam_launch_mode",
                Component.translatable(vertical
                        ? "gui.firecontrolcompat.vertical_launch"
                        : "gui.firecontrolcompat.horizontal_launch"));
    }

    private int compat$footerTop() {
        // Eight rows below the first one, plus the three group titles and the two gaps between
        // them: the footer sits under the sonar group, and every place that measures the page reads
        // the layout's own number rather than re-deriving it.
        return this.footerRowTop > 0
                ? this.footerRowTop : CONTENT_TOP + FOOTER_ROOM;
    }

    private int contentHeight() {
        return this.compat$footerRowTop() + FOOTER_HEIGHT;
    }

    /** The footer's content top actually used this layout, falling back before {@code init} ran. */
    private int compat$footerRowTop() {
        return this.footerRowTop > 0 ? this.footerRowTop : this.compat$footerTop();
    }

    /**
     * The lowest row top the footer may take without leaving the panel.
     *
     * <p>In content space, like {@link #cy(int)}: {@code panelTop + row} is the screen y. The two
     * pixels are clearance from the panel's own bottom border.</p>
     */
    private int compat$footerRowLimit() {
        return Math.max(CONTENT_TOP + 29, this.panelHeight - 7 - FOOTER_HEIGHT - 2);
    }

    /**
     * Where the footer is actually placed: it follows the page while the page fits, and stops at
     * the panel's bottom edge once the page would push it out.
     *
     * <p>{@code eye-rows built … footerIn=false} was the report this fixes: the done and cancel
     * buttons were laid out from the same scrolled flow as the rows, so on a window short enough to
     * need the scroll bar they sat past the border - the two keys that commit the page were the two
     * keys off the screen. Clamping only the <em>placement</em> keeps the scroll range unchanged
     * (every row can still be reached) while the footer stays where a hand can find it.</p>
     */
    private int compat$pinnedFooterRow() {
        int flow = this.compat$footerRowTop() - this.scroll;
        return Math.max(CONTENT_TOP + 29, Math.min(flow, this.compat$footerRowLimit()));
    }

    /**
     * Last content pixel the panel's scrollable rows may use.
     *
     * <p>{@code cy(top)} puts a row at {@code panelTop + top}, and the scissor in {@code render}
     * stops at {@code panelTop + panelHeight - 7} (the panel's own bottom border). Measuring the
     * scroll range against {@code panelHeight} alone left the last seven pixels of the page
     * unreachable - which is exactly the footer row.</p>
     *
     * <p>The footer's own band is reserved here as well, and there are two of them:</p>
     *
     * <ul>
     *   <li>the buttons alone ({@code -4}): enough while the whole page fits, because then nothing
     *       scrolls and nothing can be dragged under the hint;</li>
     *   <li>buttons <b>and</b> the hint line ({@code -FOOTER_ROOM}): used as soon as the page has to
     *       scroll, so a row scrolled to the bottom stops above the hint instead of running through
     *       it.</li>
     * </ul>
     *
     * <p>The choice is made from the page's own height rather than from the scroll position, so the
     * range is stable: a page that fits is never given a scroll bar by the band it does not use.</p>
     */
    private int visibleContentBottom() {
        int buttonsOnly = Math.max(80, this.panelHeight - 7 - FOOTER_HEIGHT - 4);
        if (this.contentHeight() <= buttonsOnly) {
            return buttonsOnly;
        }
        return Math.max(80, this.panelHeight - 7 - FOOTER_HEIGHT - FOOTER_ROOM);
    }

    private int cy(int top) {
        return this.panelTop + top - this.scroll;
    }

    private int maxScroll() {
        return Math.max(0, this.contentHeight() - this.visibleContentBottom());
    }

    // ------------------------------------------------------------------ input

    /**
     * The wheel.
     *
     * <p>This page is the active screen while it is open, so nothing above it can eat the event:
     * the pack's controller page is its parent, not its container, and a parent screen does not see
     * a child's input. What did eat the scroll was this page itself - {@code rebuildWidgets()} runs
     * {@link #init()}, and {@code init} used to reset {@code scroll} to zero, so a notch moved the
     * page and then put it back before the frame was drawn. That reset is gone; the position is
     * carried through the rebuild and clamped against the new layout.</p>
     */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int max = this.maxScroll();
        if (max > 0) {
            int from = this.scroll;
            int next = (int) Math.max(0, Math.min(max, this.scroll - scrollY * this.step));
            if (next != from) {
                this.scroll = next;
                this.rebuildWidgets();
            }
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] scrollbar: kind=wheel from={} to={} max={} bar={}",
                    from, this.scroll, max, this.compat$barThumb());
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** Where the scroll bar is drawn: {trackX, trackTop, trackWidth, trackHeight}. */
    private int[] compat$barTrack() {
        int right = this.panelLeft + this.panelWidth;
        int top = this.panelTop + 30;
        int height = this.panelHeight - 42;
        return new int[] { right - 12, top, 6, height };
    }

    /**
     * Height of the draggable thumb, never shorter than a grabbable stub.
     *
     * <p>The ratio is the <em>visible</em> window over the whole page, which is what a scroll bar
     * means; the old one divided the panel's height by the content's, which made the thumb taller
     * than its own track on every window that needed it - a thumb that cannot be dragged anywhere
     * because there is no travel left in the track.</p>
     */
    private int compat$barThumb() {
        int[] track = this.compat$barTrack();
        int visible = this.visibleContentBottom();
        int thumb = (int) ((long) track[3] * visible / Math.max(1, this.contentHeight()));
        return Math.max(16, Math.min(track[3], thumb));
    }

    /** Scroll value for a thumb whose top edge is at this screen y. */
    private int compat$scrollForThumbY(int thumbY) {
        int[] track = this.compat$barTrack();
        int thumb = this.compat$barThumb();
        int travel = Math.max(1, track[3] - thumb);
        double fraction = Math.max(0.0D, Math.min(1.0D, (thumbY - track[1]) / (double) travel));
        return (int) Math.round(fraction * this.maxScroll());
    }

    /**
     * A scroll bar of this page's own, dragged like the one on any other list.
     *
     * <p>The page used to scroll on the wheel alone and only <em>draw</em> a bar, so on a short
     * window the rows below the fold could only be reached by rolling, and the bar looked like a
     * control that did nothing. This one can be grabbed anywhere on its track, dragged, and paged
     * with the wheel.</p>
     */
    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && this.maxScroll() > 0) {
            int[] track = this.compat$barTrack();
            boolean onTrack = mouseX >= track[0] - 3 && mouseX <= track[0] + track[2] + 3
                    && mouseY >= track[1] && mouseY <= track[1] + track[3];
            if (onTrack) {
                int from = this.scroll;
                this.barDragging = true;
                int thumb = this.compat$barThumb();
                // Grabbing the thumb keeps the grab point; a click on the bare track jumps there.
                int thumbY = this.compat$thumbY();
                boolean onThumb = mouseY >= thumbY && mouseY <= thumbY + thumb;
                if (!onThumb) {
                    this.scroll = this.compat$scrollForThumbY((int) mouseY - thumb / 2);
                    this.rebuildWidgets();
                }
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "[firecontrolcompat] scrollbar: kind={} from={} to={} max={}",
                        onThumb ? "thumb" : "track", from, this.scroll, this.maxScroll());
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (this.barDragging && button == 0) {
            int from = this.scroll;
            this.scroll = this.compat$scrollForThumbY((int) mouseY - this.compat$barThumb() / 2);
            this.rebuildWidgets();
            if (from != this.scroll) {
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "[firecontrolcompat] scrollbar: kind=thumb from={} to={} max={}",
                        from, this.scroll, this.maxScroll());
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && this.barDragging) {
            this.barDragging = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    /** Top edge of the thumb, in screen coordinates. */
    private int compat$thumbY() {
        int[] track = this.compat$barTrack();
        int thumb = this.compat$barThumb();
        int travel = Math.max(1, track[3] - thumb);
        int max = this.maxScroll();
        return track[1] + (int) ((long) travel * this.scroll / Math.max(1, max));
    }

    // ------------------------------------------------------------------ drawing

    /**
     * Left empty on purpose, the way the pack leaves it: the vanilla pass blurs the world
     * and lays a dark tint over everything already drawn. This page draws its own panel
     * and then hands the widgets to {@code super.render}, so that tint landed <em>on the
     * panel and its labels</em> - the page came out dim, and text drawn before the widgets
     * looked smeared while the buttons, drawn after, stayed crisp.
     */
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // The computer's own answer may still be in flight when this page comes up, so it is
        // taken in before anything is drawn rather than in the layout alone.
        this.compat$syncLead();
        this.compat$syncLaunchMode();
        // The two sonar rows draw whatever the computer last reported, which can land after the
        // page was built. 雷达开关那一组同理。
        this.compat$refreshSonarKeys();
        this.compat$refreshRadarKeys();
        // The world behind is dimmed here instead: once, before anything of ours is drawn.
        graphics.fill(0, 0, this.width, this.height, 1744830464);
        int right = this.panelLeft + this.panelWidth;
        int bottom = this.panelTop + this.panelHeight;
        graphics.fill(this.panelLeft + 4, this.panelTop + 5, right + 5, bottom + 6, -1879048192);
        graphics.fill(this.panelLeft, this.panelTop, right, bottom, OUTLINE);
        graphics.fill(this.panelLeft + 2, this.panelTop + 2, right - 2, bottom - 2, BRASS);
        graphics.fill(this.panelLeft + 5, this.panelTop + 5, right - 5, bottom - 5, INNER_BORDER);
        graphics.fill(this.panelLeft + 7, this.panelTop + 28, right - 7, bottom - 7, BACKGROUND);
        graphics.fill(this.panelLeft + 7, this.panelTop + 7, right - 7, this.panelTop + 27, HEADER);
        graphics.fill(this.panelLeft + 8, this.panelTop + 27, right - 8, this.panelTop + 29, -7048138);
        graphics.drawCenteredString(this.font, this.title, this.width / 2, this.panelTop + 12, WHITE);

        graphics.enableScissor(this.panelLeft + 7, this.panelTop + 29, right - 7, bottom - 7);
        int left = this.panelLeft + CONTENT_LEFT;
        // The three group titles, then the two labels that sit on a field's own line. All of them
        // move with the scroll because they are read through cy().
        this.compat$section(graphics, left, this.sectionWeapons, "gui.firecontrolcompat.section_weapons");
        this.compat$section(graphics, left, this.sectionCallsign, "gui.firecontrolcompat.section_callsign");
        this.compat$section(graphics, left, this.sectionSonar, "gui.firecontrolcompat.section_sonar");
        this.compat$section(graphics, left, this.sectionRadar, "gui.firecontrolcompat.section_radar");
        this.compat$section(graphics, left, this.sectionEsm, "gui.firecontrolcompat.section_esm");
        // ECM 触发源：自己一个小标题 + 两行（两行本身是控件，在上面的 super.render 里画）。
        this.compat$section(graphics, left, this.sectionEcm, "gui.firecontrolcompat.ecm_bind");
        // 四行的字来自服务端回显，回包随时可能到（点一下、或别处改过），所以每帧照缓存重画一次。
        this.compat$refreshEcmKeys();

        // 两条动作各自的<b>子标题</b>（灰字，不占按钮宽度）。这里用专门的 sub_* 键：
        // 之前直接把 BindAction.labelKey() 当标题画，而那个键是给按钮用的带参格式串，
        // 于是页顶出现了"全屏阻塞 %s"这种占位文本。
        this.compat$section(graphics, left, this.rowEsmDeceiveT,
                "gui.firecontrolcompat.sub_esm_deceive");
        this.compat$section(graphics, left, this.rowEsmBarrageT,
                "gui.firecontrolcompat.sub_esm_barrage");
        graphics.drawString(this.font, Component.translatable("gui.firecontrolcompat.radar_name"),
                left, this.cy(this.rowName) + 5, LABEL, false);
        graphics.drawString(this.font, Component.translatable("gui.firecontrolcompat.laser_code"),
                left, this.cy(this.rowLaser) + 5, LABEL, false);
        super.render(graphics, mouseX, mouseY, partialTick);
        // The hint is drawn <b>after</b> the widgets, and at the pinned footer's own line rather
        // than at the scrolled content position: the footer is pinned, so a hint that scrolled with
        // the page would part company with the buttons it describes - and, on the window this was
        // reported on, it was drawn twelve pixels above the buttons while only four were reserved,
        // which put the line of text on top of the sonar row. The band it now occupies is
        // FOOTER_ROOM tall and sits between the last row and the buttons.
        graphics.drawString(this.font, Component.translatable("gui.firecontrolcompat.eye_settings_hint"),
                left, this.panelTop + this.compat$pinnedFooterRow() - HINT_FOOTER_GAP - this.font.lineHeight,
                DIMMED, false);
        graphics.disableScissor();
        this.compat$renderScrollbar(graphics, right, bottom);
        this.compat$syncNameBox();
    }

    /** One group title: the pack's brass colour over a hairline, so a group reads as a block. */
    private void compat$section(GuiGraphics graphics, int left, int contentTop, String key) {
        int y = this.cy(contentTop);
        if (contentTop <= 0) {
            return;
        }
        graphics.drawString(this.font, Component.translatable(key), left, y, LABEL, false);
        int lineX = left + this.font.width(Component.translatable(key)) + 6;
        int lineY = y + 4;
        if (lineX < this.panelLeft + this.panelWidth - CONTENT_LEFT) {
            graphics.fill(lineX, lineY, this.panelLeft + this.panelWidth - CONTENT_LEFT, lineY + 1, INNER_BORDER);
        }
    }

    /** The call sign currently in the box: what was typed here, else what the computer reported. */
    private String compat$nameValue() {
        if (this.pendingName != null) {
            return this.pendingName;
        }
        return RadarNameState.screenName();
    }

    private void compat$renderScrollbar(GuiGraphics graphics, int right, int bottom) {
        if (this.maxScroll() <= 0) {
            return;
        }
        int[] track = this.compat$barTrack();
        int thumb = this.compat$barThumb();
        int thumbY = this.compat$thumbY();
        // A wider, darker track than the pack's own, so it reads as something to grab: this page
        // carries its own scroll bar instead of relying on the fire control screen's, whose moving
        // lost a widget list along the way and cannot be trusted to carry ours.
        graphics.fill(track[0] - 1, track[1] - 1, track[0] + track[2] + 1, track[1] + track[3] + 1, -13357272);
        graphics.fill(track[0], track[1], track[0] + track[2], track[1] + track[3], -14342875);
        int thumbColor = this.barDragging ? -1912148 : -7048138;
        graphics.fill(track[0], thumbY, track[0] + track[2], thumbY + thumb, thumbColor);
        graphics.fill(track[0] + 1, thumbY + 1, track[0] + track[2] - 1, thumbY + thumb - 1, -4681667);
    }

    /** The call sign arrives a moment after the page is built, so it is refreshed until edited. */
    private void compat$syncNameBox() {
        if (this.nameBox == null || this.nameEdited || this.nameBox.isFocused()) {
            return;
        }
        String synced = this.compat$nameValue();
        if (!synced.equals(this.nameBox.getValue())) {
            this.nameBox.setValue(synced);
        }
    }

    /**
     * Takes the two lead values the computer sent, once, while the page is being laid out.
     *
     * <p>An edit already made on this page wins: the page is laid out again when the family is
     * changed, and re-adopting the stored pair there would silently undo the click.</p>
     */
    private void compat$adoptControllerLead() {
        if (this.leadEdited || this.controllerPos == null) {
            return;
        }
        if (!com.qkdream.firecontrolcompat.ControllerLeadClientState
                .matches(this.controllerPos, this.controllerSubLevel)) {
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "[firecontrolcompat] lead-adopt pos={} sub={} source=pending (no answer for this computer yet)",
                    this.controllerPos, this.controllerSubLevel);
            return;
        }
        com.qkdream.firecontrolcompat.LeadCannonKind synced =
                com.qkdream.firecontrolcompat.ControllerLeadClientState.kind();
        if (synced != null) {
            this.cannonKind = synced;
        }
        int charge = com.qkdream.firecontrolcompat.ControllerLeadClientState.charge();
        if (charge >= 0) {
            this.bigCharge = charge;
        }
        com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                "[firecontrolcompat] lead-adopt pos={} source=controller kind={} charge={}",
                this.controllerPos, this.cannonKind, this.bigCharge);
    }

    /**
     * Applies the computer's answer if it lands after the page is already up.
     *
     * <p>The server reads the block entity when the computer is opened, which can be a frame or
     * two after this page is built, so a single read at construction time would leave the first
     * frame - and any page built before the answer - showing the defaults.</p>
     */
    /**
     * Fills the launch mode toggle from the answer the computer sent when the page was opened.
     *
     * <p>Like the lead values it arrives a frame or two late, so the page polls for it until the
     * player touches the toggle, and never overwrites a choice made here.</p>
     */
    private void compat$syncLaunchMode() {
        if (this.launchEdited || this.controllerPos == null) {
            return;
        }
        boolean vertical = com.qkdream.firecontrolcompat.BeamLaunchModeState.screenVertical();
        if (vertical != this.verticalLaunch) {
            this.verticalLaunch = vertical;
            if (this.launchButton != null) {
                this.launchButton.setMessage(this.compat$launchText(vertical));
            }
        }
    }

    private void compat$syncLead() {
        if (this.leadEdited || this.controllerPos == null) {
            return;
        }
        if (!com.qkdream.firecontrolcompat.ControllerLeadClientState
                .matches(this.controllerPos, this.controllerSubLevel)) {
            return;
        }
        com.qkdream.firecontrolcompat.LeadCannonKind synced =
                com.qkdream.firecontrolcompat.ControllerLeadClientState.kind();
        int charge = com.qkdream.firecontrolcompat.ControllerLeadClientState.charge();
        boolean changed = false;
        if (synced != null && synced != this.cannonKind) {
            this.cannonKind = synced;
            changed = true;
        }
        if (charge >= 0 && charge != this.bigCharge) {
            this.bigCharge = charge;
            changed = true;
        }
        if (changed) {
            this.rebuildWidgets();
        }
    }

    /** Label of the cannon family the lead is currently solved for. */    private Component compat$cannonKindText() {
        return switch (this.cannonKind) {
            case SMALL_CANNON -> Component.literal("提前量：小炮");
            case MEDIUM_CANNON -> Component.literal("提前量：中炮");
            case BIG_CANNON -> Component.literal("提前量：大炮");
            default -> Component.literal("提前量：机炮");
        };
    }

    /** Next cannon family in the cycle. */
    private com.qkdream.firecontrolcompat.LeadCannonKind compat$nextCannonKind(
            com.qkdream.firecontrolcompat.LeadCannonKind kind) {
        // The autocannon is gone from this cycle: fire control 0.9.3 solves its lead itself.
        return switch (kind) {
            case SMALL_CANNON -> com.qkdream.firecontrolcompat.LeadCannonKind.MEDIUM_CANNON;
            case MEDIUM_CANNON -> com.qkdream.firecontrolcompat.LeadCannonKind.BIG_CANNON;
            default -> com.qkdream.firecontrolcompat.LeadCannonKind.SMALL_CANNON;
        };
    }

    // ------------------------------------------------------------- sonar key rows

    /**
     * One channel's row, named after the key it answers to.
     *
     * <p>All three channels belong to the same single action - "cycle the sonar target" - so they
     * share one label prefix and differ only in the channel they read.</p>
     */
    private Component compat$sonarText(RemoteControllerCompat.Type type) {
        String key = type == RemoteControllerCompat.Type.WIRELESS
                ? "gui.firecontrolcompat.sonar_key_wireless"
                : type == RemoteControllerCompat.Type.ADVANCED
                        ? "gui.firecontrolcompat.sonar_key_advanced"
                        : "gui.firecontrolcompat.sonar_key_normal";
        return Component.translatable(key, this.compat$sonarKeyName(type));
    }

    /** The wireless redstone row: one half of the frequency pair the pick answers to. */
    private Component compat$sonarFrequencyText(boolean first) {
        return Component.translatable(first
                ? "gui.firecontrolcompat.sonar_freq_a"
                : "gui.firecontrolcompat.sonar_freq_b", this.compat$sonarRedstoneName(first));
    }

    /** The item filed as that half, or the pack's own "nothing bound" word. */
    private Component compat$sonarRedstoneName(boolean first) {
        String value = first ? SonarSelectInputState.first() : SonarSelectInputState.second();
        if (value == null || value.isEmpty()) {
            return Component.translatable("gui.firecontrolcompat.select_none");
        }
        return Component.literal(value);
    }

    /** Name of the key a channel of that kind answers to, or the pack's own "unbound" word. */
    private Component compat$sonarKeyName(RemoteControllerCompat.Type type) {
        String signal;
        try {
            signal = type == RemoteControllerCompat.Type.WIRELESS
                    ? SonarSelectInputState.wirelessKey()
                    : type == RemoteControllerCompat.Type.ADVANCED
                            ? SonarSelectInputState.advancedKey()
                            : SonarSelectInputState.normalKey();
        } catch (Throwable ignored) {
            signal = null;
        }
        if (signal == null || signal.isEmpty()) {
            return Component.translatable("gui.firecontrolcompat.select_none");
        }
        try {
            return ControllerKeyMappingCompat.displayKey(type, signal);
        } catch (Throwable ignored) {
            return Component.literal(signal);
        }
    }

    /**
     * Redraws the four rows from the file the server last reported, and marks the one that is
     * waiting for a key. Called from the layout, from the capture and from every frame, because the
     * answer to the refresh request arrives after the page is already up.
     */
    private void compat$refreshSonarKeys() {
        this.compat$tone(this.sonarNormalButton, RemoteControllerCompat.Type.NORMAL);
        this.compat$tone(this.sonarAdvancedButton, RemoteControllerCompat.Type.ADVANCED);
        this.compat$tone(this.sonarWirelessButton, RemoteControllerCompat.Type.WIRELESS);
        if (this.sonarRedstoneFirstButton != null) {
            this.sonarRedstoneFirstButton.setMessage(this.compat$sonarFrequencyText(true));
        }
        if (this.sonarRedstoneSecondButton != null) {
            this.sonarRedstoneSecondButton.setMessage(this.compat$sonarFrequencyText(false));
        }
    }

    /** One key row: its label from the file, green while it is the row waiting for a press. */
    private void compat$tone(CompatToggleButton button, RemoteControllerCompat.Type type) {
        if (button == null) {
            return;
        }
        button.setMessage(this.compat$sonarText(type));
        button.setTone(this.sonarCapturing == type
                ? CompatToggleButton.Tone.GREEN
                : CompatToggleButton.Tone.NORMAL);
    }

    /** Arms one row's capture; clicking it again disarms it. */
    private void compat$captureSonarKey(RemoteControllerCompat.Type type) {
        this.sonarCapturing = this.sonarCapturing == type ? null : type;
        if (this.sonarCapturing != null) {
            this.compat$sonarMessage(type == RemoteControllerCompat.Type.WIRELESS
                    ? "message.firecontrolcompat.select_press_wireless"
                    : type == RemoteControllerCompat.Type.ADVANCED
                            ? "message.firecontrolcompat.select_press_advanced"
                            : "message.firecontrolcompat.select_press_normal");
        }
        this.compat$refreshSonarKeys();
    }

    /**
     * Files the item in hand as one half of the wireless redstone pair, the way 火控学 does it.
     *
     * <p>The pack's own input page has two frequency slots per action ({@code A} and {@code B}),
     * each filed from the item in the hand by {@code SetWirelessFrequencyPayload} - and an empty
     * hand clears that slot. This page had invented a rule of its own instead (main hand = A, off
     * hand = B, one press for both), which is why the row could read {@code stone / -} and why the
     * second half was hard to bind at all. Both halves are filed one at a time now.</p>
     */
    private void compat$bindSonarRedstone(boolean first) {
        if (this.controllerPos == null) {
            return;
        }
        PacketDistributor.sendToServer(new SonarSelectBindPayload(this.controllerPos,
                this.controllerSubLevel,
                first ? SonarSelectBindPayload.SLOT_WIRELESS_FIRST
                        : SonarSelectBindPayload.SLOT_WIRELESS_SECOND,
                ""));
        this.compat$sonarMessage("message.firecontrolcompat.select_redstone_bound");
    }

    /** Files one key for this computer; an empty signal clears it. */
    private void compat$sendSonarKey(RemoteControllerCompat.Type type, String signal) {
        if (this.controllerPos == null) {
            return;
        }
        int slot = type == RemoteControllerCompat.Type.WIRELESS
                ? SonarSelectBindPayload.SLOT_REMOTE_WIRELESS
                : type == RemoteControllerCompat.Type.ADVANCED
                        ? SonarSelectBindPayload.SLOT_REMOTE_ADVANCED
                        : SonarSelectBindPayload.SLOT_REMOTE_NORMAL;
        PacketDistributor.sendToServer(new SonarSelectBindPayload(
                this.controllerPos, this.controllerSubLevel, slot, signal == null ? "" : signal));
    }

    private void compat$sonarMessage(String key) {
        if (this.minecraft != null && this.minecraft.player != null) {
            this.minecraft.player.displayClientMessage(Component.translatable(key), true);
        }
    }

    // --------------------------------------------------------- radar power rows

    /**
     * 雷达开关这一组的一行：和声呐那一组同一套语汇（"线控普通：<键>"/"线控高级：…"/
     * "全键盘：…"），读的是另一份文件（{@link RadarPowerSelectState}）。
     *
     * <p>刻意<b>不</b>叫"按键"：这条路是给火控学的遥控器用的，全键盘遥控器本身也是一件物品、
     * 一个界面，不是 Minecraft 的键位。上一版那个独立 KeyMapping 就是被这个词带偏的产物。</p>
     */

    // ---------------------------------------------------------------- 电子干扰吊舱（一行）

    /** 行文字：{@code 电子干扰吊舱：<无|名字 @ 距离>}。 */
    private Component compat$podSlotText() {
        String value = "无";
        try {
            value = com.qkdream.firecontrolcompat.client.ClientPodSlot.label();
        } catch (Throwable ignored) {
            value = "无";
        }
        Component podPart = Component.translatable("gui.firecontrolcompat.pod_slot", value);
        // FCC: 火箭炮底座数量并进这一行 —— 行距是手写递增链，新增一行会打乱后续布局。
        try {
            int mounts = com.qkdream.firecontrolcompat.client.ClientRocketMounts.count;
            if (mounts <= 0) {
                return podPart;
            }
            return podPart.copy()
                    .append(Component.literal("  ·  "))
                    .append(Component.translatable("screen.firecontrolcompat.rocket_mount", mounts))
                    .append(Component.literal("  ·  "))
                    .append(Component.literal(
                            com.qkdream.firecontrolcompat.client.RocketLead.line()));
        } catch (Throwable ignored) {
            return podPart;
        }
    }

    /** 点一下：在候选之间循环（无 → 最近 → 下一个 → … → 无），并把新值要一次回显。 */
    private void compat$cyclePodSlot() {
        try {
            if (this.controllerPos != null) {
                PacketDistributor.sendToServer(new com.qkdream.firecontrolcompat.network.PodSlotRequestPayload(
                        this.controllerPos, this.controllerSubLevel,
                        com.qkdream.firecontrolcompat.network.PodSlotRequestPayload.MODE_CYCLE));
            }
        } catch (Throwable ignored) {
            // 一次发包失败不影响界面
        }
    }

    /** 打开页面时问一次服务端：ECM 的四个槽现在各绑的是什么（只回显，不弹任何页面）。 */
    private void compat$requestEcmSync() {
        if (this.controllerPos == null) {
            return;
        }
        try {
            PacketDistributor.sendToServer(new com.qkdream.firecontrolcompat.network.EcmBindSetPayload(
                    this.controllerPos, this.controllerSubLevel,
                    com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_OPEN, ""));
        } catch (Throwable ignored) {
            // 拿不到就显示上一次的样子
        }
    }

    /** ECM 四行里的一行：标签 + 当前值（未绑定写"未绑定"，抓键中高亮由 tone 表达）。 */
    private Component compat$ecmText(int slot) {
        String value = EcmBindSelectState.value(slot);
        Component name;
        if (value == null || value.isEmpty()) {
            name = Component.translatable("gui.firecontrolcompat.select_none");
        } else {
            try {
                name = ControllerKeyMappingCompat.displayKey(ecmTypeFor(slot), value);
            } catch (Throwable ignored) {
                name = Component.literal(value);
            }
        }
        return Component.translatable(ecmRowKey(slot), name);
    }

    /** 槽 → 那一类遥控器（无线红石 A/B 与全键盘都走 {@code Type.WIRELESS}）。 */
    private static RemoteControllerCompat.Type ecmTypeFor(int slot) {
        return switch (slot) {
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE1 ->
                    RemoteControllerCompat.Type.NORMAL;
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE2 ->
                    RemoteControllerCompat.Type.ADVANCED;
            default -> RemoteControllerCompat.Type.WIRELESS;
        };
    }

    /** 槽 → 行标签的 lang 键（都带一个 {@code %s} 给当前值）。 */
    private static String ecmRowKey(int slot) {
        return switch (slot) {
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_WIRELESS_A ->
                    "gui.firecontrolcompat.ecm_row_wireless_a";
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_WIRELESS_B ->
                    "gui.firecontrolcompat.ecm_row_wireless_b";
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE1 ->
                    "gui.firecontrolcompat.ecm_row_remote1";
            case com.qkdream.firecontrolcompat.network.EcmBindSetPayload.SLOT_REMOTE2 ->
                    "gui.firecontrolcompat.ecm_row_remote2";
            default -> "gui.firecontrolcompat.ecm_row_remote3";
        };
    }

    /**
     * 点一下 ECM 的某一行：进入/退出抓键状态。
     *
     * <p>与上面三组（声呐 / 雷达开关 / 电子战）完全同一个手势：点一下，然后按下要绑的那个键；
     * 再点一下同一行取消。抓键时把别的组放开，免得一次按键被两条动作同时吃掉。</p>
     */
    private void compat$captureEcmSlot(int slot) {
        boolean same = this.ecmCapturingSlot == slot;
        this.ecmCapturingSlot = same ? -1 : slot;
        if (!same) {
            this.esmCapturing = null;
            this.esmCapturingAction = null;
            this.radarCapturing = null;
            this.sonarCapturing = null;
            this.compat$refreshRadarKeys();
            this.compat$refreshSonarKeys();
            this.compat$refreshEsmKeys();
        }
        this.compat$refreshEcmKeys();
    }

    /** ECM 那四行在等按键：接下一个键；escape/delete/backspace 清空这一槽。 */
    private boolean compat$takeEcmKey(int keyCode, int scanCode) {
        int slot = this.ecmCapturingSlot;
        this.ecmCapturingSlot = -1;
        this.compat$refreshEcmKeys();
        if (slot < 0) {
            return true;
        }
        if (keyCode == 256 || keyCode == 259 || keyCode == 261) {
            this.compat$sendEcmKey(slot, "");
            this.compat$sonarMessage("message.firecontrolcompat.select_cleared");
            return true;
        }
        String signal = null;
        try {
            signal = ControllerKeyMappingCompat.signalForKeyboardKey(ecmTypeFor(slot), keyCode,
                    scanCode);
        } catch (Throwable ignored) {
            signal = null;
        }
        if (signal == null) {
            this.compat$sonarMessage("message.firecontrolcompat.select_key_unbound");
            return true;
        }
        this.compat$sendEcmKey(slot, signal);
        this.compat$sonarMessage("message.firecontrolcompat.select_bound");
        return true;
    }

    /** 把某个 ECM 槽的值交给服务端（空串 = 清空）。 */
    private void compat$sendEcmKey(int slot, String signal) {
        if (this.controllerPos == null) {
            return;
        }
        try {
            PacketDistributor.sendToServer(new com.qkdream.firecontrolcompat.network.EcmBindSetPayload(
                    this.controllerPos, this.controllerSubLevel, slot, signal == null ? "" : signal));
        } catch (Throwable ignored) {
            // 一次发包失败不影响界面
        }
    }

    /** 照缓存重画 ECM 五行（文字 + 抓键高亮）。 */
    private void compat$refreshEcmKeys() {
        int[] slots = EcmBindSelectState.SLOTS;
        for (int index = 0; index < this.ecmButtons.length && index < slots.length; index++) {
            CompatToggleButton button = this.ecmButtons[index];
            if (button == null) {
                continue;
            }
            button.setMessage(this.compat$ecmText(slots[index]));
            button.setTone(this.ecmCapturingSlot == slots[index]
                    ? CompatToggleButton.Tone.GREEN : CompatToggleButton.Tone.NORMAL);
        }
    }

    // ---------------------------------------------------------------- 电子战分区（ESM）

    /** 某个动作的 A 行（三条通道）在内容坐标里的位置。 */
    private int compat$esmRowA(com.qkdream.firecontrolcompat.esm.BindAction action) {
        return switch (action) {
            case ESM_DECEIVE -> this.rowEsmDeceiveA;

            default -> this.rowEsmBarrageA;
        };
    }

    /** 某个动作的 B 行（两个频点）。 */
    private int compat$esmRowB(com.qkdream.firecontrolcompat.esm.BindAction action) {
        return switch (action) {
            case ESM_DECEIVE -> this.rowEsmDeceiveB;

            default -> this.rowEsmBarrageB;
        };
    }

    /** 动作名 + 通道名 + 已绑的键（来自 {@code EsmBindState} 那份 S2C 回显）。 */
    private Component compat$esmText(com.qkdream.firecontrolcompat.esm.BindAction action,
            RemoteControllerCompat.Type type) {
        String slot = type == RemoteControllerCompat.Type.WIRELESS ? "gui.firecontrolcompat.sonar_key_wireless"
                : type == RemoteControllerCompat.Type.ADVANCED
                        ? "gui.firecontrolcompat.sonar_key_advanced"
                        : "gui.firecontrolcompat.sonar_key_normal";
        String value = EsmBindState.of(action).keyFor(type == RemoteControllerCompat.Type.WIRELESS ? 4
                : type == RemoteControllerCompat.Type.ADVANCED ? 3 : 2);
        Component name;
        if (value == null || value.isEmpty()) {
            name = Component.translatable("gui.firecontrolcompat.select_none");
        } else {
            try {
                name = ControllerKeyMappingCompat.displayKey(type, value);
            } catch (Throwable ignored) {
                name = Component.literal(value);
            }
        }
        // 动作名已经在上面那行小标题里了，按钮只写通道 + 值，避免文字溢出（与雷达开关组同构）。
        return Component.translatable(slot, name);
    }

    /** 频点行：动作名 + A/B + 已绑的频点。 */
    private Component compat$esmFrequencyText(com.qkdream.firecontrolcompat.esm.BindAction action,
            boolean first) {
        String value = EsmBindState.of(action).keyFor(first ? 0 : 1);
        Component name = value == null || value.isEmpty()
                ? Component.translatable("gui.firecontrolcompat.select_none")
                : Component.literal(value);
        return Component.translatable(
                first ? "gui.firecontrolcompat.sonar_freq_a" : "gui.firecontrolcompat.sonar_freq_b", name);
    }

    /** 照缓存重画整个电子战分区（文字 + 绿行高亮）。 */
    private void compat$refreshEsmKeys() {
        for (com.qkdream.firecontrolcompat.esm.BindAction action : ESM_ACTIONS) {
            CompatToggleButton[] keys = this.esmKeyButtons.get(action);
            if (keys != null) {
                RemoteControllerCompat.Type[] types = {RemoteControllerCompat.Type.NORMAL,
                        RemoteControllerCompat.Type.ADVANCED, RemoteControllerCompat.Type.WIRELESS};
                for (int index = 0; index < keys.length && index < types.length; index++) {
                    if (keys[index] == null) {
                        continue;
                    }
                    keys[index].setMessage(this.compat$esmText(action, types[index]));
                    boolean capturing = this.esmCapturing != null
                            && this.esmCapturingAction == action && this.esmCapturing == types[index];
                    keys[index].setTone(capturing ? CompatToggleButton.Tone.GREEN
                            : CompatToggleButton.Tone.NORMAL);
                }
            }
            CompatToggleButton[] freqs = this.esmFreqButtons.get(action);
            if (freqs != null) {
                if (freqs[0] != null) {
                    freqs[0].setMessage(this.compat$esmFrequencyText(action, true));
                }
                if (freqs[1] != null) {
                    freqs[1].setMessage(this.compat$esmFrequencyText(action, false));
                }
            }
        }
    }

    /** 让这一行动作开始听按键；再点一次取消，并放开另外两组。 */
    private void compat$captureEsmKey(com.qkdream.firecontrolcompat.esm.BindAction action,
            RemoteControllerCompat.Type type) {
        boolean same = this.esmCapturing != null && this.esmCapturingAction == action
                && this.esmCapturing == type;
        this.esmCapturing = same ? null : type;
        this.esmCapturingAction = same ? null : action;
        if (!same) {
            this.radarCapturing = null;
            this.sonarCapturing = null;
            this.compat$refreshRadarKeys();
            this.compat$refreshSonarKeys();
        }

        this.compat$refreshEsmKeys();
        if (!same) {
            try {
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "esm: capture begin action={} row={}", action.id(), type);
            } catch (Throwable ignored) {
                // 判据失败不影响交互
            }
            this.compat$sonarMessage("message.firecontrolcompat.select_capture_begin");
        }
    }

    /** 抓键成功/取消的提示音（原版 UI 点击音）。 */
    private void compat$captureSound(float pitch) {
        try {
            net.minecraft.client.Minecraft minecraft = net.minecraft.client.Minecraft.getInstance();
            minecraft.getSoundManager().play(
                    net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                            net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, pitch));
        } catch (Throwable ignored) {
            // 无声音不影响抓键
        }
    }

    /** 把手上那件物品登记成某个动作的一半频点（走 EsmBindPayload）。 */
    private void compat$bindEsmRedstone(com.qkdream.firecontrolcompat.esm.BindAction action,
            boolean first) {
        if (this.controllerPos == null) {
            return;
        }
        PacketDistributor.sendToServer(new com.qkdream.firecontrolcompat.network.EsmBindPayload(
                this.controllerPos, this.controllerSubLevel, action.id(),
                first ? com.qkdream.firecontrolcompat.network.EsmBindPayload.SLOT_WIRELESS_FIRST
                        : com.qkdream.firecontrolcompat.network.EsmBindPayload.SLOT_WIRELESS_SECOND,
                ""));
        this.compat$sonarMessage("message.firecontrolcompat.select_redstone_bound");
    }

    /** 给某个动作登记一个键（空信号清掉）。 */
    private void compat$sendEsmKey(com.qkdream.firecontrolcompat.esm.BindAction action,
            RemoteControllerCompat.Type type, String signal) {
        if (this.controllerPos == null) {
            return;
        }
        int slot = type == RemoteControllerCompat.Type.WIRELESS
                ? com.qkdream.firecontrolcompat.network.EsmBindPayload.SLOT_FULL_KEYBOARD
                : type == RemoteControllerCompat.Type.ADVANCED
                        ? com.qkdream.firecontrolcompat.network.EsmBindPayload.SLOT_WIRELINE_ADVANCED
                        : com.qkdream.firecontrolcompat.network.EsmBindPayload.SLOT_WIRELINE_NORMAL;
        PacketDistributor.sendToServer(new com.qkdream.firecontrolcompat.network.EsmBindPayload(
                this.controllerPos, this.controllerSubLevel, action.id(), slot,
                signal == null ? "" : signal));
    }

    /** 电子战那一行在等按键：接下一个键，escape/delete/backspace 交还绑定。 */
    private boolean compat$takeEsmKey(int keyCode, int scanCode) {
        com.qkdream.firecontrolcompat.esm.BindAction action = this.esmCapturingAction;
        RemoteControllerCompat.Type type = this.esmCapturing;
        this.esmCapturing = null;
        this.esmCapturingAction = null;

        this.compat$refreshEsmKeys();        if (action == null || type == null) {
            return true;
        }
        if (keyCode == 256 || keyCode == 259 || keyCode == 261) {
            this.compat$sendEsmKey(action, type, "");
            this.compat$sonarMessage("message.firecontrolcompat.select_cleared");
            this.compat$captureSound(0.6F);
            try {
                com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                        "esm: capture cancel action={} reason=esc", action.id());
            } catch (Throwable ignored) {
                // 判据失败不影响交互
            }
            return true;
        }
        try {
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "esm: capture consume key={} consumed=true screen=our-panel", keyCode);
        } catch (Throwable ignored) {
            // 判据失败不影响抓键
        }
        String signal = null;
        try {
            signal = ControllerKeyMappingCompat.signalForKeyboardKey(type, keyCode, scanCode);
        } catch (Throwable ignored) {
            signal = null;
        }
        if (signal == null) {
            this.compat$sonarMessage("message.firecontrolcompat.select_key_unbound");
            return true;
        }
        // 抓键证据：这一行直接回答"全键盘行写进去的到底是不是 key_XX 形式"。
        try {
            String normalName = null;
            String wirelessName = null;
            try {
                normalName = ControllerKeyMappingCompat.signalForKeyboardKey(
                        RemoteControllerCompat.Type.NORMAL, keyCode, scanCode);
            } catch (Throwable ignored) {
                normalName = null;
            }
            try {
                wirelessName = ControllerKeyMappingCompat.signalForKeyboardKey(
                        RemoteControllerCompat.Type.WIRELESS, keyCode, scanCode);
            } catch (Throwable ignored) {
                wirelessName = null;
            }
            int slot = type == RemoteControllerCompat.Type.WIRELESS
                    ? com.qkdream.firecontrolcompat.network.EsmBindPayload.SLOT_FULL_KEYBOARD
                    : type == RemoteControllerCompat.Type.ADVANCED
                            ? com.qkdream.firecontrolcompat.network.EsmBindPayload.SLOT_WIRELINE_ADVANCED
                            : com.qkdream.firecontrolcompat.network.EsmBindPayload.SLOT_WIRELINE_NORMAL;
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "esm: capture action={} row={} rawCode={} normalName={} wirelessName={} "
                            + "willWrite={} value={}",
                    action.id(), type, keyCode, normalName, wirelessName, slot, signal);
        } catch (Throwable ignored) {
            // 判据失败不影响写入
        }
        this.compat$sendEsmKey(action, type, signal);
        this.compat$sonarMessage("message.firecontrolcompat.select_bound");
        this.compat$captureSound(1.0F);
        try {
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "esm: capture key rawCode={} value={} sound=ui.button.click", keyCode, signal);
        } catch (Throwable ignored) {
            // 判据失败不影响写入
        }
        return true;
    }

    /** 打开页面时把四条动作的绑定各问一次服务端（各一条 EsmBindPayload，只读槽位）。 */
    private void compat$requestEsmSync() {
        if (this.controllerPos == null) {
            return;
        }
        for (com.qkdream.firecontrolcompat.esm.BindAction action : ESM_ACTIONS) {
            try {
                PacketDistributor.sendToServer(new com.qkdream.firecontrolcompat.network.EsmBindPayload(
                        this.controllerPos, this.controllerSubLevel, action.id(),
                        com.qkdream.firecontrolcompat.network.EsmBindPayload.SLOT_REFRESH, ""));
            } catch (Throwable ignored) {
                // 一条刷新失败不影响界面
            }
        }
    }
    private Component compat$radarText(RemoteControllerCompat.Type type) {
        String key = type == RemoteControllerCompat.Type.WIRELESS
                ? "gui.firecontrolcompat.sonar_key_wireless"
                : type == RemoteControllerCompat.Type.ADVANCED
                        ? "gui.firecontrolcompat.sonar_key_advanced"
                        : "gui.firecontrolcompat.sonar_key_normal";
        return Component.translatable(key, this.compat$radarKeyName(type));
    }

    /** 无线红石那一行：雷达开关答应的一半频点。 */
    private Component compat$radarFrequencyText(boolean first) {
        return Component.translatable(first
                ? "gui.firecontrolcompat.sonar_freq_a"
                : "gui.firecontrolcompat.sonar_freq_b", this.compat$radarRedstoneName(first));
    }

    private Component compat$radarRedstoneName(boolean first) {
        String value;
        try {
            value = first ? RadarPowerSelectState.first() : RadarPowerSelectState.second();
        } catch (Throwable ignored) {
            value = null;
        }
        if (value == null || value.isEmpty()) {
            return Component.translatable("gui.firecontrolcompat.select_none");
        }
        return Component.literal(value);
    }

    private Component compat$radarKeyName(RemoteControllerCompat.Type type) {
        String signal;
        try {
            signal = type == RemoteControllerCompat.Type.WIRELESS
                    ? RadarPowerSelectState.keyboardKey()
                    : type == RemoteControllerCompat.Type.ADVANCED
                            ? RadarPowerSelectState.advancedKey()
                            : RadarPowerSelectState.normalKey();
        } catch (Throwable ignored) {
            signal = null;
        }
        if (signal == null || signal.isEmpty()) {
            return Component.translatable("gui.firecontrolcompat.select_none");
        }
        try {
            return ControllerKeyMappingCompat.displayKey(type, signal);
        } catch (Throwable ignored) {
            return Component.literal(signal);
        }
    }

    /** 按服务器最后报的绑定重画雷达开关那一组，并标出正在等按键的那一行。 */
    private void compat$refreshRadarKeys() {
        this.compat$radarTone(this.radarNormalButton, RemoteControllerCompat.Type.NORMAL);
        this.compat$radarTone(this.radarAdvancedButton, RemoteControllerCompat.Type.ADVANCED);
        this.compat$radarTone(this.radarKeyboardButton, RemoteControllerCompat.Type.WIRELESS);
        if (this.radarRedstoneFirstButton != null) {
            this.radarRedstoneFirstButton.setMessage(this.compat$radarFrequencyText(true));
        }
        if (this.radarRedstoneSecondButton != null) {
            this.radarRedstoneSecondButton.setMessage(this.compat$radarFrequencyText(false));
        }
    }

    private void compat$radarTone(CompatToggleButton button, RemoteControllerCompat.Type type) {
        if (button == null) {
            return;
        }
        button.setMessage(this.compat$radarText(type));
        button.setTone(this.radarCapturing == type
                ? CompatToggleButton.Tone.GREEN
                : CompatToggleButton.Tone.NORMAL);
    }

    /** 让这一行开始听按键；再点一次取消。 */
    private void compat$captureRadarKey(RemoteControllerCompat.Type type) {
        this.radarCapturing = this.radarCapturing == type ? null : type;
        // 声呐那边正在等按键的话先放开：两条动作不能同时抓同一个按键。
        if (this.radarCapturing != null) {
            this.sonarCapturing = null;
            this.compat$refreshSonarKeys();
            this.compat$sonarMessage(type == RemoteControllerCompat.Type.WIRELESS
                    ? "message.firecontrolcompat.select_press_wireless"
                    : type == RemoteControllerCompat.Type.ADVANCED
                            ? "message.firecontrolcompat.select_press_advanced"
                            : "message.firecontrolcompat.select_press_normal");
        }
        this.compat$refreshRadarKeys();
    }

    /** 把手上那件物品登记成雷达开关的一半频点，空手清掉这一半。 */
    private void compat$bindRadarRedstone(boolean first) {
        if (this.controllerPos == null) {
            return;
        }
        PacketDistributor.sendToServer(new com.qkdream.firecontrolcompat.network.RadarPowerBindPayload(
                this.controllerPos, this.controllerSubLevel,
                first ? com.qkdream.firecontrolcompat.network.RadarPowerBindPayload.SLOT_WIRELESS_FIRST
                        : com.qkdream.firecontrolcompat.network.RadarPowerBindPayload.SLOT_WIRELESS_SECOND,
                ""));
        this.compat$sonarMessage("message.firecontrolcompat.select_redstone_bound");
    }

    /** 给这台计算机的雷达开关登记一个键；空信号清掉。 */
    private void compat$sendRadarKey(RemoteControllerCompat.Type type, String signal) {
        if (this.controllerPos == null) {
            return;
        }
        int slot = type == RemoteControllerCompat.Type.WIRELESS
                ? com.qkdream.firecontrolcompat.network.RadarPowerBindPayload.SLOT_FULL_KEYBOARD
                : type == RemoteControllerCompat.Type.ADVANCED
                        ? com.qkdream.firecontrolcompat.network.RadarPowerBindPayload.SLOT_WIRELINE_ADVANCED
                        : com.qkdream.firecontrolcompat.network.RadarPowerBindPayload.SLOT_WIRELINE_NORMAL;
        PacketDistributor.sendToServer(new com.qkdream.firecontrolcompat.network.RadarPowerBindPayload(
                this.controllerPos, this.controllerSubLevel, slot, signal == null ? "" : signal));
    }

    /** 雷达开关那一行在等按键：接下一个键，escape/delete/backspace 交还绑定。 */
    private boolean compat$takeRadarKey(int keyCode, int scanCode) {
        RemoteControllerCompat.Type type = this.radarCapturing;
        this.radarCapturing = null;
        this.compat$refreshRadarKeys();
        if (keyCode == 256 || keyCode == 259 || keyCode == 261) {
            this.compat$sendRadarKey(type, "");
            this.compat$sonarMessage("message.firecontrolcompat.select_cleared");
            return true;
        }
        try {
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "esm: capture consume key={} consumed=true screen=our-panel", keyCode);
        } catch (Throwable ignored) {
            // 判据失败不影响抓键
        }
        String signal = null;
        try {
            signal = ControllerKeyMappingCompat.signalForKeyboardKey(type, keyCode, scanCode);
        } catch (Throwable ignored) {
            signal = null;
        }
        if (signal == null) {
            this.compat$sonarMessage("message.firecontrolcompat.select_key_unbound");
            return true;
        }
        this.compat$sendRadarKey(type, signal);
        this.compat$sonarMessage("message.firecontrolcompat.select_bound");
        return true;
    }

    /**
     * Takes the next key press for whichever row is waiting for one.
     *
     * <p>Escape, delete and backspace all hand the binding back, the way the sonar page's own
     * capture does, so a wrong key is not something the crew has to live with.</p>
     *
     * <p>雷达开关那一组先问：它和声呐那一组不会同时处于抓键状态（抓一边会放开另一边），
     * 所以这个顺序只是让"最后点的那一行"说了算。</p>
     */
    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 注意：ESC 曾经在这里"顺手清掉吊舱绑定"，把刚绑好的吊舱写成了 pod=none
        //（`pod-slot: set … pod=none` 那行就是这么来的）。吊舱现在只读展示，
        // 解绑只走"潜行右键计算机"这一个明确手势，这里不再清任何东西。
        if (this.ecmCapturingSlot >= 0) {
            return this.compat$takeEcmKey(keyCode, scanCode);
        }
        if (this.esmCapturing != null) {
            return this.compat$takeEsmKey(keyCode, scanCode);
        }
        if (this.radarCapturing != null) {
            return this.compat$takeRadarKey(keyCode, scanCode);
        }
        if (this.sonarCapturing == null) {
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        RemoteControllerCompat.Type type = this.sonarCapturing;
        this.sonarCapturing = null;
        this.compat$refreshSonarKeys();
        if (keyCode == 256 || keyCode == 259 || keyCode == 261) {
            this.compat$sendSonarKey(type, "");
            this.compat$sonarMessage("message.firecontrolcompat.select_cleared");
            return true;
        }
        try {
            com.qkdream.firecontrolcompat.FireControlCompat.LOGGER.info(
                    "esm: capture consume key={} consumed=true screen=our-panel", keyCode);
        } catch (Throwable ignored) {
            // 判据失败不影响抓键
        }
        String signal = null;
        try {
            signal = ControllerKeyMappingCompat.signalForKeyboardKey(type, keyCode, scanCode);
        } catch (Throwable ignored) {
            signal = null;
        }
        if (signal == null) {
            this.compat$sonarMessage("message.firecontrolcompat.select_key_unbound");
            return true;
        }
        this.compat$sendSonarKey(type, signal);
        this.compat$sonarMessage("message.firecontrolcompat.select_bound");
        return true;
    }

}
