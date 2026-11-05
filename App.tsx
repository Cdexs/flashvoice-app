import React, {useEffect, useState} from 'react';
import {NativeModules, Platform, StatusBar} from 'react-native';
import {SafeAreaProvider} from 'react-native-safe-area-context';
import OnboardingScreen from './src/features/onboarding/OnboardingScreen';
import SettingsScreen from './src/features/settings/SettingsScreen';
import VoiceTestScreen from './src/features/voice/VoiceTestScreen';

// LiveKit RN：注册 WebRTC 全局（Android 侧；iOS 待 pod 安装后在 mac 上启用）
if (Platform.OS === 'android') {
  // eslint-disable-next-line @typescript-eslint/no-var-requires
  const {registerGlobals} = require('@livekit/react-native');
  registerGlobals();
}

type Screen = 'onboarding' | 'settings' | 'voicetest';

export default function App(): React.JSX.Element {
  const [screen, setScreen] = useState<Screen>('onboarding');

  useEffect(() => {
    // 工具栏设置键从键盘跳入：直达设置页（一次性标记）
    const {KeyboardSettings} = NativeModules as {
      KeyboardSettings: {getLaunchTarget(): Promise<string | null>};
    };
    KeyboardSettings.getLaunchTarget?.()
      .then(target => {
        if (target === 'settings') {
          setScreen('settings');
        }
      })
      .catch(() => {});
  }, []);

  return (
    <SafeAreaProvider>
      <StatusBar barStyle="default" />
      {screen === 'onboarding' ? (
        <OnboardingScreen onGoSettings={() => setScreen('settings')} />
      ) : screen === 'settings' ? (
        <SettingsScreen
          onBack={() => setScreen('onboarding')}
          onGoVoiceTest={() => setScreen('voicetest')}
        />
      ) : (
        <VoiceTestScreen onBack={() => setScreen('settings')} />
      )}
    </SafeAreaProvider>
  );
}
