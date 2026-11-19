import React, {useCallback, useEffect, useState} from 'react';
import {AppState, NativeModules, Platform, StatusBar} from 'react-native';
import {SafeAreaProvider, SafeAreaView} from 'react-native-safe-area-context';
import OnboardingScreen from './src/features/onboarding/OnboardingScreen';
import SettingsScreen from './src/features/settings/SettingsScreen';
import VoiceTestScreen from './src/features/voice/VoiceTestScreen';
import {BRAND} from './src/shared/BrandUi';

// LiveKit RN：注册 WebRTC 全局（Android 侧；iOS 待 pod 安装后在 mac 上启用）
if (Platform.OS === 'android') {
  // eslint-disable-next-line @typescript-eslint/no-var-requires
  const {registerGlobals} = require('@livekit/react-native');
  registerGlobals();
}

type Screen = 'onboarding' | 'settings' | 'voicetest';

export default function App(): React.JSX.Element {
  const [screen, setScreen] = useState<Screen>('onboarding');

  const checkLaunchTarget = useCallback(() => {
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

  useEffect(() => {
    // 工具栏/更多选项设置键从键盘跳入：冷启动及后台切前台均检查一次性跳转标记
    checkLaunchTarget();
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') {
        checkLaunchTarget();
      }
    });
    return () => sub.remove();
  }, [checkLaunchTarget]);

  return (
    <SafeAreaProvider>
      <SafeAreaView
        edges={['top', 'left', 'right']}
        style={{flex: 1, backgroundColor: BRAND.canvas}}>
        <StatusBar barStyle="dark-content" />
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
      </SafeAreaView>
    </SafeAreaProvider>
  );
}
