import React, {useCallback, useEffect, useMemo, useRef, useState} from 'react';
import {
  BackHandler,
  NativeModules,
  PanResponder,
  Platform,
  Pressable,
  ScrollView,
  StyleSheet,
  Switch,
  Text,
  TextInput,
  View,
} from 'react-native';
import {
  FUZZY_PAIRS,
  THEME_COLORS,
  type ThemeMode,
} from '../../shared/imeConfig';
import {
  BRAND,
  BrandButton,
  BrandIcon,
  FeatureGlyph,
  SectionEyebrow,
  SubPageHeader,
  VersionPill,
  fetchAppVersion,
  formatVersionTag,
  sharedStyles,
  type GlyphKind,
} from '../../shared/BrandUi';

type HapticStrength = 'weak' | 'normal' | 'high' | 'strong';

const {KeyboardSettings} = NativeModules as {
  KeyboardSettings: {
    getSettings(): Promise<{
      themeMode: string;
      fuzzyEnabled: string[];
      predictEnabled: boolean;
      letterCase: string;
      haptics: boolean;
      hapticStrength?: string;
      sound: boolean;
      configVersion: number;
    }>;
    setThemeMode(mode: string): void;
    setFuzzyEnabled(ids: string[]): void;
    setPredict(value: boolean): void;
    setLetterCase(mode: string): void;
    setHaptics(value: boolean): void;
    setHapticStrength(strength: string): void;
    setSound(value: boolean): void;
    setVoiceGateway(url: string): void;
    setVoiceToken(token: string): void;
    getVoiceConfig(): Promise<{gatewayUrl: string; hasToken: boolean}>;
    getDeployStatus(): Promise<{bundledVersion: string; dataReady: boolean}>;
  };
};

type SubPage = 'main' | 'colorScheme' | 'letterCase' | 'flashAsr' | 'aliyunAsr';

const LETTER_CASE_OPTIONS: {
  id: 'upper' | 'lower';
  title: string;
  desc: string;
  previewChar: string;
}[] = [
  {
    id: 'upper',
    title: '大写',
    desc: '中文输入状态下键帽上所有字母大写显示',
    previewChar: 'A',
  },
  {
    id: 'lower',
    title: '小写',
    desc: '中文输入状态下键帽上所有字母小写显示',
    previewChar: 'a',
  },
];

const HAPTIC_LEVELS: {
  id: HapticStrength;
  label: string;
  desc: string;
  index: number;
}[] = [
  {id: 'weak', label: '弱', desc: '弱 - 轻柔细腻的震动反馈', index: 0},
  {id: 'normal', label: '一般', desc: '一般 - 适中均衡的震动反馈', index: 1},
  {id: 'high', label: '较强', desc: '较强 - 清脆明快的震动反馈', index: 2},
  {id: 'strong', label: '最强', desc: '最强 - 饱满有力的震动反馈', index: 3},
];

function normalizeHapticStrength(v?: string): HapticStrength {
  if (v === 'weak' || v === 'normal' || v === 'high') return v;
  if (v === 'medium') return 'normal';
  return 'strong';
}

function BrandSwitch({
  value,
  onValueChange,
}: {
  value: boolean;
  onValueChange: (next: boolean) => void;
}) {
  return (
    <Switch
      value={value}
      onValueChange={onValueChange}
      trackColor={{false: BRAND.trackOff, true: BRAND.orangeTrack}}
      thumbColor={value ? BRAND.orange : '#FFFFFF'}
    />
  );
}

/** 反馈震动强度四档滑动条（支持拖动与点击切换：弱 / 一般 / 较强 / 最强） */
function HapticStrengthSlider({
  value,
  disabled,
  onChange,
}: {
  value: HapticStrength;
  disabled?: boolean;
  onChange: (next: HapticStrength) => void;
}) {
  const trackWidthRef = useRef(0);
  const valueRef = useRef(value);
  valueRef.current = value;
  const onChangeRef = useRef(onChange);
  onChangeRef.current = onChange;

  const currentItem =
    HAPTIC_LEVELS.find(item => item.id === value) ?? HAPTIC_LEVELS[3];
  const progressRatio = currentItem.index / 3;

  const pickByLocationX = useCallback((locationX: number, forceEmit: boolean) => {
    const w = trackWidthRef.current;
    if (w <= 0) return;
    const clamped = Math.max(0, Math.min(w, locationX - 14));
    const ratio = clamped / w;
    const idx = Math.max(0, Math.min(3, Math.round(ratio * 3)));
    const next: HapticStrength = HAPTIC_LEVELS[idx].id;
    if (forceEmit || next !== valueRef.current) {
      valueRef.current = next;
      onChangeRef.current(next);
    }
  }, []);

  const panResponder = useMemo(
    () =>
      PanResponder.create({
        onStartShouldSetPanResponder: () => !disabled,
        onMoveShouldSetPanResponder: () => !disabled,
        onPanResponderGrant: evt => {
          pickByLocationX(evt.nativeEvent.locationX, true);
        },
        onPanResponderMove: evt => {
          pickByLocationX(evt.nativeEvent.locationX, false);
        },
        onPanResponderTerminationRequest: () => false,
      }),
    [disabled, pickByLocationX],
  );

  return (
    <View style={[styles.sliderBlock, disabled && styles.sliderDisabled]}>
      <View style={styles.rowBetween}>
        <Text style={styles.itemText}>反馈震动强度</Text>
        <View style={styles.sliderValuePill}>
          <Text style={styles.sliderValueTag}>{currentItem.label}</Text>
        </View>
      </View>

      <View
        style={styles.sliderTouchArea}
        onLayout={e => {
          trackWidthRef.current = Math.max(1, e.nativeEvent.layout.width - 28);
        }}
        {...panResponder.panHandlers}>
        <View style={styles.sliderTrack} pointerEvents="none">
          <View
            style={[
              styles.sliderTrackFill,
              {width: `${progressRatio * 100}%`},
            ]}
          />
          {HAPTIC_LEVELS.map(level => {
            const leftPct = `${(level.index * 100) / 3}%` as `${number}%`;
            const active = level.index <= currentItem.index;
            return (
              <View
                key={level.id}
                style={[
                  styles.sliderDot,
                  {left: leftPct},
                  active && styles.sliderDotActive,
                ]}
              />
            );
          })}
          <View
            style={[
              styles.sliderThumb,
              {left: `${progressRatio * 100}%`},
            ]}
          />
        </View>
      </View>

      <View style={styles.sliderLabelsRow}>
        {HAPTIC_LEVELS.map(level => {
          const selected = level.id === value;
          return (
            <Pressable
              key={level.id}
              disabled={disabled}
              onPress={() => onChange(level.id)}
              style={styles.sliderLabelBtn}>
              <Text
                style={[
                  styles.sliderLabelText,
                  selected && styles.sliderLabelTextActive,
                ]}>
                {level.label}
              </Text>
            </Pressable>
          );
        })}
      </View>

      <Text style={styles.hint}>
        {disabled ? '开启触感反馈后可实时预览震动档位' : currentItem.desc}
      </Text>
    </View>
  );
}

const THUMB_ROW_1 = ['Q', 'W', 'E', 'R', 'T', 'Y', 'U', 'I', 'O', 'P'];
const THUMB_ROW_2 = ['A', 'S', 'D', 'F', 'G', 'H', 'J', 'K', 'L'];
const THUMB_ROW_3 = ['Z', 'X', 'C', 'V', 'B', 'N', 'M'];

function themeDisplayLabel(mode: ThemeMode): string {
  if (mode === 'light') return '浅色';
  if (mode === 'dark') return '深色';
  return '跟随系统';
}

/** 二级入口列表项：精细功能徽章 + 双行标题备注 + 右侧状态胶囊与圆角方向箭 */
function NavRow({
  glyph,
  title,
  subtitle,
  statusText,
  statusPositive,
  onPress,
}: {
  glyph: GlyphKind;
  title: string;
  subtitle: string;
  statusText?: string;
  statusPositive?: boolean;
  onPress: () => void;
}) {
  return (
    <Pressable
      onPress={onPress}
      android_ripple={{color: BRAND.orangeSoftPressed}}
      style={({pressed}) => [
        sharedStyles.navCard,
        pressed && sharedStyles.navCardPressed,
      ]}>
      <View style={styles.navLeft}>
        <FeatureGlyph kind={glyph} />
        <View style={styles.navTextCol}>
          <Text style={styles.navTitle}>{title}</Text>
          <Text style={styles.navSubtitle}>{subtitle}</Text>
        </View>
      </View>
      <View style={styles.navRight}>
        {!!statusText && (
          <View
            style={[
              styles.statusPill,
              statusPositive && styles.statusPillPositive,
            ]}>
            <Text
              style={[
                styles.statusPillText,
                statusPositive && styles.statusPillTextPositive,
              ]}>
              {statusText}
            </Text>
          </View>
        )}
        <View style={styles.navArrowCircle}>
          <Text style={styles.navArrow}>›</Text>
        </View>
      </View>
    </Pressable>
  );
}

/** 键盘配色缩略图预览组件（读取 shared/ime-config/theme.json 单一事实源） */
function KeyboardThumbnail({variant}: {variant: 'light' | 'dark'}) {
  const p = THEME_COLORS[variant];
  const keyStyle = {
    backgroundColor: p.keyBackground,
    borderBottomColor: p.keyShadow,
  };
  const specialStyle = {
    backgroundColor: p.specialKeyBackground,
    borderBottomColor: p.specialKeyShadow,
  };
  return (
    <View style={[styles.thumbBoard, {backgroundColor: p.keyboardBackground}]}>
      <View style={styles.thumbToolbar}>
        <View style={styles.thumbToolbarLeft}>
          {[0, 1, 2, 3].map(i => (
            <View
              key={i}
              style={[
                styles.thumbToolDot,
                {
                  backgroundColor: p.toolbarButtonBg,
                  borderColor: p.toolbarButtonBorder,
                },
              ]}
            />
          ))}
        </View>
        <View
          style={[
            styles.thumbToolDot,
            {
              backgroundColor: p.toolbarButtonBg,
              borderColor: p.toolbarButtonBorder,
            },
          ]}
        />
      </View>

      <View style={styles.thumbRow}>
        {THUMB_ROW_1.map(k => (
          <View key={k} style={[styles.thumbKey, keyStyle]}>
            <Text style={[styles.thumbKeyText, {color: p.keyText}]}>{k}</Text>
          </View>
        ))}
      </View>

      <View style={styles.thumbRow}>
        <View style={styles.thumbHalfSpacer} />
        {THUMB_ROW_2.map(k => (
          <View key={k} style={[styles.thumbKey, keyStyle]}>
            <Text style={[styles.thumbKeyText, {color: p.keyText}]}>{k}</Text>
          </View>
        ))}
        <View style={styles.thumbHalfSpacer} />
      </View>

      <View style={styles.thumbRow}>
        <View style={[styles.thumbKeyWide, specialStyle]} />
        {THUMB_ROW_3.map(k => (
          <View key={k} style={[styles.thumbKey, keyStyle]}>
            <Text style={[styles.thumbKeyText, {color: p.keyText}]}>{k}</Text>
          </View>
        ))}
        <View style={[styles.thumbKeyWide, specialStyle]} />
      </View>

      <View style={styles.thumbRow}>
        <View style={[styles.thumbKeyMed, specialStyle]} />
        <View style={[styles.thumbKeyMed, specialStyle]} />
        <View style={[styles.thumbKeySmall, keyStyle]} />
        <View style={[styles.thumbSpace, specialStyle]} />
        <View style={[styles.thumbKeySmall, keyStyle]} />
        <View style={[styles.thumbKeyMed, specialStyle]} />
        <View style={[styles.thumbKeyMed, specialStyle]} />
      </View>
    </View>
  );
}

export default function SettingsScreen({
  onBack: _onBack,
  onGoVoiceTest,
}: {
  onBack: () => void;
  onGoVoiceTest?: () => void;
}) {
  const [subPage, setSubPage] = useState<SubPage>('main');
  const [appVersion, setAppVersion] = useState<string>('0.1');
  const [themeMode, setThemeMode] = useState<ThemeMode>('system');
  const [fuzzy, setFuzzy] = useState<Set<string>>(new Set());
  const [predict, setPredictState] = useState(true);
  const [letterCase, setLetterCaseState] = useState<'upper' | 'lower'>('upper');
  const [haptics, setHaptics] = useState(true);
  const [hapticStrength, setHapticStrengthState] = useState<HapticStrength>('strong');
  const [sound, setSound] = useState(false);
  const [gatewayUrl, setGatewayUrl] = useState('');
  const [token, setToken] = useState('');
  const [hasToken, setHasToken] = useState(false);
  const [voiceSavedTip, setVoiceSavedTip] = useState(false);
  const [deploy, setDeploy] = useState<{
    bundledVersion: string;
    dataReady: boolean;
  } | null>(null);

  const load = useCallback(async () => {
    fetchAppVersion().then(setAppVersion);
    try {
      const s = await KeyboardSettings.getSettings();
      setThemeMode((s.themeMode as ThemeMode) ?? 'system');
      setFuzzy(new Set(s.fuzzyEnabled ?? []));
      setPredictState(s.predictEnabled ?? true);
      setLetterCaseState(s.letterCase === 'lower' ? 'lower' : 'upper');
      setHaptics(s.haptics ?? true);
      setHapticStrengthState(normalizeHapticStrength(s.hapticStrength));
      setSound(s.sound ?? false);
      setDeploy(await KeyboardSettings.getDeployStatus());
      try {
        const v = await KeyboardSettings.getVoiceConfig();
        setGatewayUrl(v.gatewayUrl ?? '');
        setHasToken(v.hasToken ?? false);
      } catch {
        // 模块未就绪时静默
      }
    } catch {
      // 模块未就绪时静默（iOS/macOS 构建前）
    }
  }, []);

  useEffect(() => {
    load();
  }, [load]);

  // 系统物理返回键在二级面板时回到主设置页
  useEffect(() => {
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      if (subPage !== 'main') {
        setSubPage('main');
        return true;
      }
      return false;
    });
    return () => sub.remove();
  }, [subPage]);

  const toggleFuzzy = (id: string, on: boolean) => {
    const next = new Set(fuzzy);
    if (on) {
      next.add(id);
    } else {
      next.delete(id);
    }
    setFuzzy(next);
    KeyboardSettings.setFuzzyEnabled?.(Array.from(next));
  };

  const selectTheme = (mode: ThemeMode) => {
    setThemeMode(mode);
    KeyboardSettings.setThemeMode?.(mode);
  };

  if (subPage === 'colorScheme') {
    return (
      <ScrollView style={sharedStyles.scroll} contentContainerStyle={sharedStyles.container}>
        <SubPageHeader title="键盘配色方案" onBack={() => setSubPage('main')} />

        <Text style={styles.subPageDesc}>
          选择键盘显示色彩方案，点击卡片可预览并立即应用
        </Text>

        <View style={styles.schemeGrid}>
          {(['light', 'dark'] as const).map(scheme => {
            const selected = themeMode === scheme;
            const label = scheme === 'light' ? '浅色主题' : '深色主题';
            return (
              <Pressable
                key={scheme}
                onPress={() => selectTheme(scheme)}
                style={({pressed}) => [
                  styles.schemeCard,
                  selected && styles.schemeCardSelected,
                  pressed && sharedStyles.navCardPressed,
                ]}>
                <KeyboardThumbnail variant={scheme} />
                <View style={styles.schemeFooter}>
                  <Text
                    style={[
                      styles.schemeLabel,
                      selected && styles.schemeLabelSelected,
                    ]}>
                    {label}
                  </Text>
                  <View
                    style={[
                      styles.radioCircle,
                      selected && styles.radioCircleSelected,
                    ]}>
                    {selected && <View style={styles.radioDot} />}
                  </View>
                </View>
              </Pressable>
            );
          })}
        </View>

        <View style={[sharedStyles.card, {marginTop: 14}]}>
          <View style={styles.rowBetween}>
            <View style={styles.rowContentFlex}>
              <Text style={styles.itemText}>跟随系统深浅色</Text>
              <Text style={styles.hint}>
                开启后随系统夜间模式自动切换浅色或深色主题
              </Text>
            </View>
            <BrandSwitch
              value={themeMode === 'system'}
              onValueChange={on => selectTheme(on ? 'system' : 'light')}
            />
          </View>
        </View>
      </ScrollView>
    );
  }

  if (subPage === 'letterCase') {
    return (
      <ScrollView style={sharedStyles.scroll} contentContainerStyle={sharedStyles.container}>
        <SubPageHeader title="中文键盘字母显示" onBack={() => setSubPage('main')} />

        <Text style={styles.subPageDesc}>
          选择中文输入状态下键帽字母的视觉大小写样式
        </Text>

        <View style={sharedStyles.navGroup}>
          {LETTER_CASE_OPTIONS.map(opt => {
            const selected = letterCase === opt.id;
            return (
              <Pressable
                key={opt.id}
                onPress={() => {
                  setLetterCaseState(opt.id);
                  KeyboardSettings.setLetterCase?.(opt.id);
                }}
                android_ripple={{color: BRAND.orangeSoftPressed}}
                style={({pressed}) => [
                  sharedStyles.navCard,
                  selected && styles.choiceCardSelected,
                  pressed && sharedStyles.navCardPressed,
                ]}>
                <View style={styles.navLeft}>
                  <View
                    style={[
                      styles.keycapPreview,
                      selected && styles.keycapPreviewSelected,
                    ]}>
                    <Text
                      style={[
                        styles.keycapPreviewText,
                        selected && styles.keycapPreviewTextSelected,
                      ]}>
                      {opt.previewChar}
                    </Text>
                  </View>
                  <View style={styles.navTextCol}>
                    <Text style={styles.navTitle}>{opt.title}</Text>
                    <Text style={styles.navSubtitle}>{opt.desc}</Text>
                  </View>
                </View>
                <View
                  style={[
                    styles.radioCircle,
                    selected && styles.radioCircleSelected,
                  ]}>
                  {selected && <View style={styles.radioDot} />}
                </View>
              </Pressable>
            );
          })}
        </View>

        <View style={[sharedStyles.card, styles.noteCard]}>
          <Text style={styles.hint}>
            注意：此处设置仅对中文输入状态下键帽显示起作用，英文输入状态下键帽字母显示跟随 Shift 键状态。
          </Text>
        </View>
      </ScrollView>
    );
  }

  if (subPage === 'flashAsr') {
    return (
      <ScrollView style={sharedStyles.scroll} contentContainerStyle={sharedStyles.container}>
        <SubPageHeader title="FlashASR 服务" onBack={() => setSubPage('main')} />

        <View style={[sharedStyles.card, styles.formCard]}>
          <View style={styles.cardTitleRow}>
            <FeatureGlyph kind="flashAsr" />
            <View style={styles.rowContentFlex}>
              <Text style={styles.cardHeading}>语音网关连接配置</Text>
              <Text style={styles.hint}>连接自托管 LiveKit 与 FlashASR 流式识别节点</Text>
            </View>
          </View>

          <View style={sharedStyles.innerDivider} />

          <Text style={styles.fieldLabel}>
            LiveKit 服务器地址（wss:// 开头）
          </Text>
          <TextInput
            style={styles.input}
            value={gatewayUrl}
            onChangeText={t => {
              setGatewayUrl(t);
              setVoiceSavedTip(false);
            }}
            placeholder="wss://your-livekit-server"
            placeholderTextColor={BRAND.inkMuted}
            autoCapitalize="none"
            autoCorrect={false}
          />

          <Text style={styles.fieldLabel}>
            Access Token（{hasToken ? '已设置 ✔' : '未设置'}）
          </Text>
          <TextInput
            style={[styles.input, styles.inputMultiline]}
            value={token}
            onChangeText={t => {
              setToken(t);
              setVoiceSavedTip(false);
            }}
            placeholder={hasToken ? '留空保持不变' : '粘贴后端签发的 JWT Token'}
            placeholderTextColor={BRAND.inkMuted}
            autoCapitalize="none"
            autoCorrect={false}
            secureTextEntry
            multiline
          />

          <View style={styles.formActions}>
            <BrandButton
              title={voiceSavedTip ? '已保存语音配置 ✔' : '保存语音配置'}
              variant="primary"
              onPress={() => {
                KeyboardSettings.setVoiceGateway?.(gatewayUrl.trim());
                if (token.trim().length > 0) {
                  KeyboardSettings.setVoiceToken?.(token.trim());
                  setToken('');
                  setHasToken(true);
                }
                setVoiceSavedTip(true);
              }}
            />
            {Platform.OS === 'ios' && (
              <Text style={styles.hint}>
                iOS 键盘扩展无麦克风权限（系统限制），语音输入暂在主应用内提供
              </Text>
            )}
            {Platform.OS === 'android' && onGoVoiceTest && (
              <BrandButton
                title="打开语音输入测试页"
                variant="secondary"
                onPress={onGoVoiceTest}
              />
            )}
          </View>
        </View>
      </ScrollView>
    );
  }

  if (subPage === 'aliyunAsr') {
    return (
      <ScrollView style={sharedStyles.scroll} contentContainerStyle={sharedStyles.container}>
        <SubPageHeader title="阿里云ASR服务" onBack={() => setSubPage('main')} />

        <View style={[sharedStyles.card, styles.formCard]}>
          <View style={styles.cardTitleRow}>
            <FeatureGlyph kind="cloudAsr" />
            <View style={styles.rowContentFlex}>
              <Text style={styles.cardHeading}>阿里云语音识别服务接入</Text>
              <Text style={styles.hint}>Paraformer / 一句话识别适配通道</Text>
            </View>
          </View>
          <View style={sharedStyles.innerDivider} />
          <Text style={styles.bodyCopy}>
            用于配置阿里云智能语音交互参数。当前版本已打通自部署 FlashASR（LiveKit + ASR 网关），阿里云直连适配器将在后续版本提供参数配置与鉴权支持。
          </Text>
        </View>
      </ScrollView>
    );
  }

  const gatewayConfigured = gatewayUrl.trim().length > 0;

  return (
    <ScrollView style={sharedStyles.scroll} contentContainerStyle={sharedStyles.container}>
      {/* 品牌统一页头 */}
      <View style={styles.mainHeaderCard}>
        <BrandIcon size={46} />
        <View style={styles.mainHeaderText}>
          <View style={styles.mainHeaderTitleRow}>
            <Text style={styles.mainHeaderTitle}>键盘设置</Text>
            <VersionPill version={appVersion} />
          </View>
          <Text style={styles.mainHeaderSub}>
            飞音输入法 · 样式、触感与引擎配置
          </Text>
        </View>
      </View>

      <SectionEyebrow title="外观" />
      <View style={sharedStyles.navGroup}>
        <NavRow
          glyph="palette"
          title="键盘配色方案"
          subtitle="选择键盘显示色彩方案"
          statusText={themeDisplayLabel(themeMode)}
          onPress={() => setSubPage('colorScheme')}
        />
        <NavRow
          glyph="letter"
          title="中文键盘字母显示"
          subtitle="选择中文输入键盘字母大小写方式"
          statusText={letterCase === 'upper' ? '大写' : '小写'}
          onPress={() => setSubPage('letterCase')}
        />
      </View>

      <SectionEyebrow title="模糊拼音" />
      <View style={sharedStyles.card}>
        <View style={styles.cardTitleRow}>
          <FeatureGlyph kind="fuzzy" />
          <View style={styles.rowContentFlex}>
            <Text style={styles.cardHeading}>模糊音容错</Text>
            <Text style={styles.hint}>自动兼容相近声母或韵母拼写</Text>
          </View>
          <View style={styles.countPill}>
            <Text style={styles.countPillText}>已选 {fuzzy.size}</Text>
          </View>
        </View>

        <View style={sharedStyles.innerDivider} />

        {FUZZY_PAIRS.map((p, index) => (
          <View key={p.id}>
            <View style={styles.rowBetween}>
              <Text style={styles.itemText}>{p.label}</Text>
              <BrandSwitch
                value={fuzzy.has(p.id)}
                onValueChange={on => toggleFuzzy(p.id, on)}
              />
            </View>
            {index < FUZZY_PAIRS.length - 1 && (
              <View style={sharedStyles.innerDivider} />
            )}
          </View>
        ))}

        <View style={styles.inlineNotice}>
          <Text style={styles.hint}>
            修改后下次唤起键盘自动生效（重新部署约数秒，方案 §4.5）
          </Text>
        </View>
      </View>

      <SectionEyebrow title="智能联想" />
      <View style={sharedStyles.card}>
        <View style={styles.rowBetween}>
          <View style={styles.rowLeftWithGlyph}>
            <FeatureGlyph kind="spark" />
            <View style={styles.rowContentFlex}>
              <Text style={styles.itemText}>根据上文联想后续文字</Text>
              <Text style={styles.hint}>
                上屏一个词后自动给出接续候选；空格上屏首选，回退键取消联想
              </Text>
            </View>
          </View>
          <BrandSwitch
            value={predict}
            onValueChange={v => {
              setPredictState(v);
              KeyboardSettings.setPredict?.(v);
            }}
          />
        </View>
      </View>

      <SectionEyebrow title="按键反馈" />
      <View style={sharedStyles.card}>
        <View style={styles.rowBetween}>
          <View style={styles.rowLeftWithGlyph}>
            <FeatureGlyph kind="haptic" />
            <Text style={styles.itemText}>触感反馈</Text>
          </View>
          <BrandSwitch
            value={haptics}
            onValueChange={v => {
              setHaptics(v);
              KeyboardSettings.setHaptics?.(v);
            }}
          />
        </View>

        <View style={sharedStyles.innerDivider} />

        <HapticStrengthSlider
          value={hapticStrength}
          disabled={!haptics}
          onChange={strength => {
            setHapticStrengthState(strength);
            KeyboardSettings.setHapticStrength?.(strength);
          }}
        />

        <View style={sharedStyles.innerDivider} />

        <View style={styles.rowBetween}>
          <View style={styles.rowLeftWithGlyph}>
            <FeatureGlyph kind="sound" />
            <Text style={styles.itemText}>按键音</Text>
          </View>
          <BrandSwitch
            value={sound}
            onValueChange={v => {
              setSound(v);
              KeyboardSettings.setSound?.(v);
            }}
          />
        </View>
      </View>

      <SectionEyebrow title="语音输入" />
      <View style={sharedStyles.navGroup}>
        <NavRow
          glyph="flashAsr"
          title="FlashASR 服务"
          subtitle="配置独立部署的FlashASR飞音服务端参数信息"
          statusText={gatewayConfigured ? '已配置' : '未配置'}
          statusPositive={gatewayConfigured}
          onPress={() => setSubPage('flashAsr')}
        />
        <NavRow
          glyph="cloudAsr"
          title="阿里云ASR服务"
          subtitle="连接使用阿里云语音识别服务"
          statusText="未配置"
          onPress={() => setSubPage('aliyunAsr')}
        />
      </View>

      <SectionEyebrow title="诊断与引擎" />
      <View style={sharedStyles.card}>
        <View style={styles.cardTitleRow}>
          <FeatureGlyph kind="engine" />
          <View style={styles.rowContentFlex}>
            <Text style={styles.cardHeading}>RIME 引擎与词库状态</Text>
            <Text style={styles.hint}>
              当前应用 {formatVersionTag(appVersion)}
            </Text>
          </View>
        </View>

        <View style={sharedStyles.innerDivider} />

        <View style={styles.diagRow}>
          <Text style={styles.diagLabel}>预置词库版本</Text>
          <Text style={styles.diagValue}>
            {deploy?.bundledVersion ?? '未知'}
          </Text>
        </View>
        <View style={sharedStyles.innerDivider} />
        <View style={styles.diagRow}>
          <Text style={styles.diagLabel}>数据部署状态</Text>
          <View
            style={[
              styles.statusPill,
              deploy?.dataReady && styles.statusPillPositive,
            ]}>
            <Text
              style={[
                styles.statusPillText,
                deploy?.dataReady && styles.statusPillTextPositive,
              ]}>
              {deploy ? (deploy.dataReady ? '已就绪' : '未就绪') : '检测中'}
            </Text>
          </View>
        </View>
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  mainHeaderCard: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 14,
    backgroundColor: BRAND.card,
    borderRadius: 22,
    paddingVertical: 15,
    paddingHorizontal: 16,
    borderWidth: 1,
    borderColor: BRAND.cardBorder,
    elevation: 1.5,
    shadowColor: '#14161A',
    shadowOpacity: 0.04,
    shadowRadius: 8,
    shadowOffset: {width: 0, height: 2},
    marginBottom: 4,
  },
  mainHeaderText: {
    flex: 1,
  },
  mainHeaderTitleRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
  },
  mainHeaderTitle: {
    fontSize: 21,
    fontWeight: '700',
    color: BRAND.ink,
    letterSpacing: -0.2,
  },
  mainHeaderSub: {
    fontSize: 12.5,
    color: BRAND.inkMuted,
    marginTop: 3,
  },
  subPageDesc: {
    fontSize: 13.5,
    color: BRAND.inkMuted,
    marginBottom: 14,
    paddingHorizontal: 2,
  },
  navLeft: {
    flexDirection: 'row',
    alignItems: 'center',
    flex: 1,
    gap: 12,
    paddingRight: 10,
  },
  navTextCol: {
    flex: 1,
  },
  navTitle: {
    fontSize: 15.5,
    fontWeight: '600',
    color: BRAND.ink,
  },
  navSubtitle: {
    fontSize: 12.5,
    color: BRAND.inkMuted,
    marginTop: 2.5,
    lineHeight: 17,
  },
  navRight: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
  },
  statusPill: {
    backgroundColor: BRAND.canvas,
    borderRadius: 999,
    paddingHorizontal: 9,
    paddingVertical: 3.5,
    borderWidth: 1,
    borderColor: BRAND.cardBorder,
  },
  statusPillPositive: {
    backgroundColor: BRAND.successSoft,
    borderColor: BRAND.successBorder,
  },
  statusPillText: {
    fontSize: 11.5,
    fontWeight: '600',
    color: BRAND.inkSecondary,
  },
  statusPillTextPositive: {
    color: BRAND.success,
  },
  navArrowCircle: {
    width: 26,
    height: 26,
    borderRadius: 13,
    backgroundColor: BRAND.canvas,
    alignItems: 'center',
    justifyContent: 'center',
  },
  navArrow: {
    fontSize: 18,
    color: BRAND.inkMuted,
    lineHeight: 20,
    fontWeight: '500',
  },
  cardTitleRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
  },
  cardHeading: {
    fontSize: 15.5,
    fontWeight: '600',
    color: BRAND.ink,
  },
  countPill: {
    backgroundColor: BRAND.orangeSoft,
    borderRadius: 999,
    paddingHorizontal: 10,
    paddingVertical: 3,
    borderWidth: 1,
    borderColor: BRAND.orangeBorder,
  },
  countPillText: {
    fontSize: 11.5,
    fontWeight: '600',
    color: BRAND.orangeDeep,
  },
  inlineNotice: {
    marginTop: 12,
    backgroundColor: BRAND.cardMuted,
    borderRadius: 12,
    paddingVertical: 9,
    paddingHorizontal: 12,
  },
  rowBetween: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    gap: 12,
  },
  rowLeftWithGlyph: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    flex: 1,
  },
  rowContentFlex: {
    flex: 1,
    gap: 2,
  },
  schemeGrid: {
    flexDirection: 'row',
    gap: 12,
  },
  schemeCard: {
    flex: 1,
    backgroundColor: BRAND.card,
    borderRadius: 18,
    padding: 10,
    borderWidth: 1.5,
    borderColor: BRAND.cardBorder,
    elevation: 1,
  },
  schemeCardSelected: {
    borderColor: BRAND.orange,
    backgroundColor: BRAND.orangeTint,
    borderWidth: 1.8,
  },
  schemeFooter: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    marginTop: 10,
    paddingHorizontal: 4,
  },
  schemeLabel: {
    fontSize: 14.5,
    fontWeight: '600',
    color: BRAND.ink,
  },
  schemeLabelSelected: {
    color: BRAND.orangeDeep,
  },
  radioCircle: {
    width: 20,
    height: 20,
    borderRadius: 10,
    borderWidth: 1.6,
    borderColor: '#C5C0B8',
    alignItems: 'center',
    justifyContent: 'center',
  },
  radioCircleSelected: {
    borderColor: BRAND.orange,
    backgroundColor: BRAND.orangeSoft,
  },
  radioDot: {
    width: 10,
    height: 10,
    borderRadius: 5,
    backgroundColor: BRAND.orange,
  },
  keycapPreview: {
    width: 38,
    height: 38,
    borderRadius: 10,
    backgroundColor: BRAND.cardMuted,
    borderWidth: 1,
    borderColor: BRAND.cardBorder,
    borderBottomWidth: 2.5,
    borderBottomColor: '#DCD7CE',
    alignItems: 'center',
    justifyContent: 'center',
  },
  keycapPreviewSelected: {
    backgroundColor: BRAND.orangeSoft,
    borderColor: BRAND.orangeBorder,
    borderBottomColor: '#FFB780',
  },
  keycapPreviewText: {
    fontSize: 18,
    fontWeight: '700',
    color: BRAND.ink,
  },
  keycapPreviewTextSelected: {
    color: BRAND.orangeDeep,
  },
  choiceCardSelected: {
    borderWidth: 1.6,
    borderColor: BRAND.orange,
    backgroundColor: BRAND.orangeTint,
  },
  noteCard: {
    marginTop: 14,
    backgroundColor: BRAND.cardMuted,
  },
  formCard: {
    gap: 10,
  },
  fieldLabel: {
    fontSize: 13,
    fontWeight: '600',
    color: BRAND.inkSecondary,
    marginTop: 2,
  },
  input: {
    backgroundColor: BRAND.cardMuted,
    borderWidth: 1,
    borderColor: BRAND.cardBorder,
    borderRadius: 12,
    paddingHorizontal: 13,
    paddingVertical: 10,
    fontSize: 14,
    color: BRAND.ink,
  },
  inputMultiline: {
    minHeight: 72,
    textAlignVertical: 'top',
  },
  formActions: {
    marginTop: 6,
    gap: 10,
  },
  bodyCopy: {
    fontSize: 14,
    color: BRAND.inkSecondary,
    lineHeight: 22,
  },
  diagRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
  },
  diagLabel: {
    fontSize: 14,
    color: BRAND.inkSecondary,
  },
  diagValue: {
    fontSize: 13.5,
    fontWeight: '600',
    color: BRAND.ink,
  },
  thumbBoard: {
    borderRadius: 10,
    padding: 5,
    gap: 3,
  },
  thumbToolbar: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    alignItems: 'center',
    marginBottom: 2,
  },
  thumbToolbarLeft: {
    flexDirection: 'row',
    gap: 3,
  },
  thumbToolDot: {
    width: 9,
    height: 9,
    borderRadius: 4.5,
    borderWidth: 0.5,
  },
  thumbRow: {
    flexDirection: 'row',
    gap: 2,
    alignItems: 'center',
  },
  thumbHalfSpacer: {
    flex: 0.5,
  },
  thumbKey: {
    flex: 1,
    height: 14,
    borderRadius: 2.5,
    borderBottomWidth: 1.5,
    alignItems: 'center',
    justifyContent: 'center',
  },
  thumbKeyWide: {
    flex: 1.4,
    height: 14,
    borderRadius: 2.5,
    borderBottomWidth: 1.5,
  },
  thumbKeyMed: {
    flex: 1.2,
    height: 14,
    borderRadius: 2.5,
    borderBottomWidth: 1.5,
  },
  thumbKeySmall: {
    flex: 0.9,
    height: 14,
    borderRadius: 2.5,
    borderBottomWidth: 1.5,
  },
  thumbSpace: {
    flex: 3.4,
    height: 14,
    borderRadius: 2.5,
    borderBottomWidth: 1.5,
  },
  thumbKeyText: {
    fontSize: 7,
    fontWeight: '500',
  },
  itemText: {
    fontSize: 15.5,
    fontWeight: '500',
    color: BRAND.ink,
  },
  hint: {
    fontSize: 12.5,
    color: BRAND.inkMuted,
    lineHeight: 18,
  },
  sliderBlock: {
    gap: 6,
    paddingVertical: 2,
  },
  sliderDisabled: {
    opacity: 0.45,
  },
  sliderValuePill: {
    backgroundColor: BRAND.orangeSoft,
    borderWidth: 1,
    borderColor: BRAND.orangeBorder,
    borderRadius: 999,
    paddingHorizontal: 10,
    paddingVertical: 2.5,
  },
  sliderValueTag: {
    fontSize: 12,
    fontWeight: '700',
    color: BRAND.orangeDeep,
  },
  sliderTouchArea: {
    height: 38,
    justifyContent: 'center',
    paddingHorizontal: 14,
  },
  sliderTrack: {
    height: 5,
    borderRadius: 2.5,
    backgroundColor: '#E5E1D9',
    justifyContent: 'center',
    position: 'relative',
  },
  sliderTrackFill: {
    position: 'absolute',
    left: 0,
    top: 0,
    bottom: 0,
    borderRadius: 2.5,
    backgroundColor: BRAND.orange,
  },
  sliderDot: {
    position: 'absolute',
    width: 9,
    height: 9,
    borderRadius: 4.5,
    marginLeft: -4.5,
    backgroundColor: '#CFCAC0',
  },
  sliderDotActive: {
    backgroundColor: BRAND.orange,
  },
  sliderThumb: {
    position: 'absolute',
    width: 22,
    height: 22,
    borderRadius: 11,
    marginLeft: -11,
    backgroundColor: '#FFFFFF',
    borderWidth: 2.5,
    borderColor: BRAND.orange,
    elevation: 3,
    shadowColor: BRAND.orangeIconCore,
    shadowOpacity: 0.25,
    shadowRadius: 4,
    shadowOffset: {width: 0, height: 1},
  },
  sliderLabelsRow: {
    flexDirection: 'row',
    justifyContent: 'space-between',
    paddingHorizontal: 2,
  },
  sliderLabelBtn: {
    paddingVertical: 3,
    paddingHorizontal: 6,
    minWidth: 38,
    alignItems: 'center',
  },
  sliderLabelText: {
    fontSize: 13,
    color: BRAND.inkMuted,
  },
  sliderLabelTextActive: {
    color: BRAND.orangeDeep,
    fontWeight: '700',
  },
});
