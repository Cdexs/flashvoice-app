import React, {useState} from 'react';
import {StatusBar} from 'react-native';
import {SafeAreaProvider} from 'react-native-safe-area-context';
import OnboardingScreen from './src/features/onboarding/OnboardingScreen';
import SettingsScreen from './src/features/settings/SettingsScreen';

export default function App(): React.JSX.Element {
  const [screen, setScreen] = useState<'onboarding' | 'settings'>('onboarding');

  return (
    <SafeAreaProvider>
      <StatusBar barStyle="default" />
      {screen === 'onboarding' ? (
        <OnboardingScreen onGoSettings={() => setScreen('settings')} />
      ) : (
        <SettingsScreen onBack={() => setScreen('onboarding')} />
      )}
    </SafeAreaProvider>
  );
}
