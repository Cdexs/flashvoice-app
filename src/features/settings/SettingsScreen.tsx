import React, {useCallback, useEffect, useState} from 'react';
import {
  Button,
  NativeModules,
  Platform,
  ScrollView,
  StyleSheet,
  Switch,
  Text,
  TextInput,
  View,
} from 'react-native';
import {FUZZY_PAIRS, type ThemeMode} from '../../shared/imeConfig';

const {KeyboardSettings} = NativeModules as {
  KeyboardSettings: {
    getSettings(): Promise<{
      themeMode: string;
      fuzzyEnabled: string[];
      predictEnabled: boolean;
      keyboardHeightDp: number;
      keyboardWidthPct: number;
      haptics: boolean;
      sound: boolean;
      configVersion: number;
    }>;
    setThemeMode(mode: string): void;
    setFuzzyEnabled(ids: string[]): void;
    setPredict(value: boolean): void;
    setKeyboardHeight(dp: number): void;
    setKeyboardWidth(pct: number): void;
    setHaptics(value: boolean): void;
    setSound(value: boolean): void;
    setVoiceGateway(url: string): void;
    setVoiceToken(token: string): void;
    getVoiceConfig(): Promise<{gatewayUrl: string; hasToken: boolean}>;
    getDeployStatus(): Promise<{bundledVersion: string; dataReady: boolean}>;
  };
};

const THEME_OPTIONS: {id: ThemeMode; label: string}[] = [
  {id: 'system', label: '跟随系统'},
  {id: 'light', label: '白天'},
  {id: 'dark', label: '黑夜'},
];

export default function SettingsScreen({
  onBack,
  onGoVoiceTest,
}: {
  onBack: () => void;
  onGoVoiceTest?: () => void;
}) {
  const [themeMode, setThemeMode] = useState<ThemeMode>('system');
  const [fuzzy, setFuzzy] = useState<Set<string>>(new Set());
  const [predict, setPredictState] = useState(true);
  const [rowHeight, setRowHeight] = useState(46);
  const [widthPct, setWidthPct] = useState(100);
  const [haptics, setHaptics] = useState(true);
  const [sound, setSound] = useState(false);
  const [gatewayUrl, setGatewayUrl] = useState('');
  const [token, setToken] = useState('');
  const [hasToken, setHasToken] = useState(false);
  const [deploy, setDeploy] = useState<{
    bundledVersion: string;
    dataReady: boolean;
  } | null>(null);

  const load = useCallback(async () => {
    try {
      const s = await KeyboardSettings.getSettings();
      setThemeMode((s.themeMode as ThemeMode) ?? 'system');
      setFuzzy(new Set(s.fuzzyEnabled ?? []));
      setPredictState(s.predictEnabled ?? true);
      setRowHeight(s.keyboardHeightDp ?? 46);
      setWidthPct(s.keyboardWidthPct ?? 100);
      setHaptics(s.haptics ?? true);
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

  return (
    <ScrollView style={styles.scroll} contentContainerStyle={styles.container}>
      <View style={styles.headerRow}>
        {Platform.OS === 'android' && <Button title="← 返回" onPress={onBack} />}
        <Text style={styles.title}>键盘设置</Text>
      </View>

      <Text style={styles.section}>外观</Text>
      <View style={styles.card}>
        <View style={styles.rowButtons}>
          {THEME_OPTIONS.map(o => (
            <Button
              key={o.id}
              title={(themeMode === o.id ? '● ' : '') + o.label}
              onPress={() => {
                setThemeMode(o.id);
                KeyboardSettings.setThemeMode?.(o.id);
              }}
            />
          ))}
        </View>
        <Text style={styles.hint}>
          跟随系统时，键盘自动切换白天/黑夜配色（方案 §4.4）
        </Text>
      </View>

      <Text style={styles.section}>模糊拼音</Text>
      <View style={styles.card}>
        {FUZZY_PAIRS.map(p => (
          <View key={p.id} style={styles.rowBetween}>
            <Text style={styles.itemText}>{p.label}</Text>
            <Switch
              value={fuzzy.has(p.id)}
              onValueChange={on => toggleFuzzy(p.id, on)}
            />
          </View>
        ))}
        <Text style={styles.hint}>
          修改后下次唤起键盘自动生效（重新部署约数秒，方案 §4.5）
        </Text>
      </View>

      <Text style={styles.section}>智能联想</Text>
      <View style={styles.card}>
        <View style={styles.rowBetween}>
          <Text style={styles.itemText}>根据上文联想后续文字</Text>
          <Switch
            value={predict}
            onValueChange={v => {
              setPredictState(v);
              KeyboardSettings.setPredict?.(v);
            }}
          />
        </View>
        <Text style={styles.hint}>
          上屏一个词后自动给出接续候选；空格上屏首选，回退键取消联想
        </Text>
      </View>

      <Text style={styles.section}>键盘尺寸</Text>
      <View style={styles.card}>
        <View style={styles.rowBetween}>
          <Text style={styles.itemText}>键盘高度</Text>
          <View style={styles.stepper}>
            <Button
              title="－"
              onPress={() => {
                const v = Math.max(36, rowHeight - 2);
                setRowHeight(v);
                KeyboardSettings.setKeyboardHeight?.(v);
              }}
            />
            <Text style={styles.stepperValue}>{rowHeight}dp</Text>
            <Button
              title="＋"
              onPress={() => {
                const v = Math.min(64, rowHeight + 2);
                setRowHeight(v);
                KeyboardSettings.setKeyboardHeight?.(v);
              }}
            />
          </View>
        </View>
        <View style={styles.rowBetween}>
          <Text style={styles.itemText}>键盘宽度（占屏比）</Text>
          <View style={styles.stepper}>
            <Button
              title="－"
              onPress={() => {
                const v = Math.max(80, widthPct - 5);
                setWidthPct(v);
                KeyboardSettings.setKeyboardWidth?.(v);
              }}
            />
            <Text style={styles.stepperValue}>{widthPct}%</Text>
            <Button
              title="＋"
              onPress={() => {
                const v = Math.min(100, widthPct + 5);
                setWidthPct(v);
                KeyboardSettings.setKeyboardWidth?.(v);
              }}
            />
          </View>
        </View>
        <Text style={styles.hint}>
          宽度小于 100% 时键盘居中显示；下次唤起键盘生效
        </Text>
      </View>

      <Text style={styles.section}>按键反馈</Text>
      <View style={styles.card}>
        <View style={styles.rowBetween}>
          <Text style={styles.itemText}>触感反馈</Text>
          <Switch
            value={haptics}
            onValueChange={v => {
              setHaptics(v);
              KeyboardSettings.setHaptics?.(v);
            }}
          />
        </View>
        <View style={styles.rowBetween}>
          <Text style={styles.itemText}>按键音</Text>
          <Switch
            value={sound}
            onValueChange={v => {
              setSound(v);
              KeyboardSettings.setSound?.(v);
            }}
          />
        </View>
      </View>

      <Text style={styles.section}>语音输入（LiveKit → ASR 网关）</Text>
      <View style={styles.card}>
        <Text style={styles.hint}>
          LiveKit 服务器地址（由后端提供，wss:// 开头）
        </Text>
        <TextInput
          style={styles.input}
          value={gatewayUrl}
          onChangeText={setGatewayUrl}
          placeholder="wss://your-livekit-server"
          autoCapitalize="none"
          autoCorrect={false}
        />
        <Text style={styles.hint}>
          Access Token（JWT，含房间与发布权限；{hasToken ? '已设置 ✔' : '未设置'}）
        </Text>
        <TextInput
          style={styles.input}
          value={token}
          onChangeText={setToken}
          placeholder={hasToken ? '留空保持不变' : '粘贴后端签发的 Token'}
          autoCapitalize="none"
          autoCorrect={false}
          secureTextEntry
          multiline
        />
        <Button
          title="保存语音配置"
          onPress={() => {
            KeyboardSettings.setVoiceGateway?.(gatewayUrl.trim());
            if (token.trim().length > 0) {
              KeyboardSettings.setVoiceToken?.(token.trim());
              setToken('');
              setHasToken(true);
            }
          }}
        />
        {Platform.OS === 'ios' && (
          <Text style={styles.hint}>
            iOS 键盘扩展无麦克风权限（系统限制），语音输入暂在主应用内提供
          </Text>
        )}
        {Platform.OS === 'android' && onGoVoiceTest && (
          <Button title="打开语音输入测试页 →" onPress={onGoVoiceTest} />
        )}
      </View>

      <Text style={styles.section}>诊断</Text>
      <View style={styles.card}>
        <Text style={styles.hint}>
          词库版本：{deploy?.bundledVersion ?? '未知'} · 数据就绪：
          {deploy ? (deploy.dataReady ? '是' : '否') : '…'}
        </Text>
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  scroll: {flexGrow: 1, backgroundColor: '#F4F6F9'},
  container: {padding: 20, paddingBottom: 48},
  headerRow: {flexDirection: 'row', alignItems: 'center', gap: 12, marginBottom: 16},
  title: {fontSize: 24, fontWeight: '700', color: '#111'},
  section: {fontSize: 14, fontWeight: '700', color: '#778', marginTop: 18, marginBottom: 8},
  card: {backgroundColor: '#FFF', borderRadius: 12, padding: 14, gap: 10, elevation: 1},
  rowBetween: {flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center'},
  rowButtons: {flexDirection: 'row', justifyContent: 'space-between', gap: 8},
  stepper: {flexDirection: 'row', alignItems: 'center', gap: 10},
  stepperValue: {fontSize: 15, fontWeight: '600', color: '#222', minWidth: 56, textAlign: 'center'},
  itemText: {fontSize: 16, color: '#222'},
  hint: {fontSize: 12, color: '#889', lineHeight: 18},
  input: {
    borderWidth: 1,
    borderColor: '#D8DCE3',
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 8,
    fontSize: 14,
    color: '#222',
  },
});
