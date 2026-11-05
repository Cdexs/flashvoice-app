import React, {useCallback, useEffect, useState} from 'react';
import {
  Button,
  NativeModules,
  Platform,
  ScrollView,
  StyleSheet,
  Text,
  View,
} from 'react-native';

const {KeyboardSettings} = NativeModules as {
  KeyboardSettings: {
    isDefaultIme(): Promise<boolean>;
    openImeSettings(): void;
  };
};

const isAndroid = Platform.OS === 'android';

export default function OnboardingScreen({
  onGoSettings,
}: {
  onGoSettings: () => void;
}) {
  const [isDefault, setIsDefault] = useState<boolean | null>(null);

  const check = useCallback(async () => {
    if (!isAndroid) {
      setIsDefault(true);
      return;
    }
    try {
      setIsDefault(await KeyboardSettings.isDefaultIme());
    } catch {
      setIsDefault(false);
    }
  }, []);

  useEffect(() => {
    check();
  }, [check]);

  return (
    <ScrollView
      contentContainerStyle={styles.container}
      style={styles.scroll}>
      <Text style={styles.title}>FlashVoice 输入法</Text>
      <Text style={styles.subtitle}>
        RIME 引擎 + 雾凇拼音 · 全键盘拼音 · 模糊音 · 深浅色主题
      </Text>

      <View style={styles.card}>
        <Text style={styles.stepTitle}>第 1 步 · 启用输入法</Text>
        <Text style={styles.stepBody}>
          打开系统设置的"键盘管理"（输入法设置），打开 FlashVoice 输入法开关。
        </Text>
        {isAndroid && (
          <Button
            title="前往系统设置启用"
            onPress={() => KeyboardSettings.openImeSettings()}
          />
        )}
        {!isAndroid && (
          <Text style={styles.stepBody}>
            iOS：设置 → 通用 → 键盘 → 键盘 → 添加新键盘 → FlashVoice
          </Text>
        )}
      </View>

      <View style={styles.card}>
        <Text style={styles.stepTitle}>第 2 步 · 切换到 FlashVoice</Text>
        <Text style={styles.stepBody}>
          在任意输入框中呼出键盘，点键盘上的 🌐（或输入法切换键）选择 FlashVoice。
        </Text>
      </View>

      <View style={styles.card}>
        <Text style={styles.stepTitle}>
          状态：{isDefault === null ? '检测中…' : isDefault ? '✅ 已设为默认输入法' : '尚未设为默认'}
        </Text>
        <Button title="重新检测" onPress={check} />
      </View>

      <View style={styles.footer}>
        <Button title="打开键盘设置 →" onPress={onGoSettings} />
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  scroll: {flexGrow: 1, backgroundColor: '#F4F6F9'},
  container: {padding: 20, paddingTop: 60},
  title: {fontSize: 28, fontWeight: '700', color: '#111'},
  subtitle: {fontSize: 14, color: '#556', marginTop: 6, marginBottom: 24},
  card: {
    backgroundColor: '#FFF',
    borderRadius: 12,
    padding: 16,
    marginBottom: 14,
    gap: 10,
    elevation: 1,
  },
  stepTitle: {fontSize: 17, fontWeight: '600', color: '#111'},
  stepBody: {fontSize: 14, color: '#445', lineHeight: 21},
  footer: {marginTop: 8, marginBottom: 40},
});
