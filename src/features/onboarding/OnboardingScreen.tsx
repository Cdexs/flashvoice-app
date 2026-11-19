import React, {useCallback, useEffect, useState} from 'react';
import {
  AppState,
  NativeModules,
  Platform,
  Pressable,
  ScrollView,
  StyleSheet,
  Text,
  View,
} from 'react-native';
import {
  APP_DISPLAY_NAME,
  BRAND,
  BrandButton,
  BrandIcon,
  FeatureGlyph,
  SLOGAN_TEXT,
  SectionEyebrow,
  VersionPill,
  fetchAppVersion,
  sharedStyles,
} from '../../shared/BrandUi';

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
  const [appVersion, setAppVersion] = useState<string>('0.1');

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
    fetchAppVersion().then(setAppVersion);
    check();
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') {
        check();
      }
    });
    return () => sub.remove();
  }, [check]);

  const statusReady = isDefault === true;
  const statusPending = isDefault === false;

  return (
    <ScrollView
      contentContainerStyle={sharedStyles.container}
      style={sharedStyles.scroll}>
      {/* 品牌 Hero 区：新图标 + 名称 + 版本号 + Slogan */}
      <View style={styles.heroBanner}>
        <BrandIcon size={66} />
        <View style={styles.heroTitleRow}>
          <Text style={styles.heroTitle}>{APP_DISPLAY_NAME}</Text>
          <VersionPill version={appVersion} />
        </View>
        <View style={styles.sloganPill}>
          <View style={styles.sloganDot} />
          <Text style={styles.sloganText}>{SLOGAN_TEXT}</Text>
          <View style={styles.sloganDot} />
        </View>
      </View>

      {/* 当前激活状态卡片 */}
      <View style={styles.statusCard}>
        <View style={styles.statusLeft}>
          <View
            style={[
              styles.statusHalo,
              statusReady
                ? styles.statusHaloOk
                : statusPending
                ? styles.statusHaloPending
                : styles.statusHaloLoading,
            ]}>
            <View
              style={[
                styles.statusDot,
                statusReady
                  ? styles.statusDotOk
                  : statusPending
                  ? styles.statusDotPending
                  : styles.statusDotLoading,
              ]}
            />
          </View>
          <View style={styles.statusTextCol}>
            <Text style={styles.statusLabel}>当前输入法状态</Text>
            <Text style={styles.statusValue}>
              {isDefault === null
                ? '正在检测…'
                : isDefault
                ? '已设为默认输入法'
                : '尚未设为默认输入法'}
            </Text>
          </View>
        </View>
        <Pressable
          onPress={check}
          android_ripple={{color: BRAND.orangeSoftPressed}}
          style={({pressed}) => [
            styles.refreshBtn,
            pressed && styles.refreshBtnPressed,
          ]}>
          <Text style={styles.refreshBtnText}>重新检测</Text>
        </Pressable>
      </View>

      <SectionEyebrow title="使用指引" />

      <View style={styles.stepCard}>
        <View style={styles.stepHeader}>
          <View
            style={[
              styles.stepBadge,
              !statusReady && styles.stepBadgeHighlight,
            ]}>
            <Text
              style={[
                styles.stepBadgeText,
                !statusReady && styles.stepBadgeTextHighlight,
              ]}>
              1
            </Text>
          </View>
          <Text style={styles.stepTitle}>启用输入法</Text>
        </View>
        <Text style={styles.stepBody}>
          打开系统设置的“键盘管理”（输入法设置），开启 飞音输入法 开关。
        </Text>
        {isAndroid ? (
          <View style={styles.stepAction}>
            <BrandButton
              title="前往系统设置启用"
              variant="primary"
              onPress={() => KeyboardSettings.openImeSettings()}
            />
          </View>
        ) : (
          <Text style={styles.stepBody}>
            iOS：设置 → 通用 → 键盘 → 键盘 → 添加新键盘 → 飞音输入法
          </Text>
        )}
      </View>

      <View style={styles.stepCard}>
        <View style={styles.stepHeader}>
          <View style={styles.stepBadge}>
            <Text style={styles.stepBadgeText}>2</Text>
          </View>
          <Text style={styles.stepTitle}>切换到飞音输入法</Text>
        </View>
        <Text style={styles.stepBody}>
          在系统设置中，将当前输入法选择为飞音输入法
        </Text>
      </View>

      <SectionEyebrow title="个性化配置" />

      <Pressable
        onPress={onGoSettings}
        android_ripple={{color: BRAND.orangeSoftPressed}}
        style={({pressed}) => [
          sharedStyles.navCard,
          pressed && sharedStyles.navCardPressed,
        ]}>
        <View style={styles.navLeft}>
          <FeatureGlyph kind="keypad" />
          <View style={styles.navTextCol}>
            <Text style={styles.navTitle}>输入法选项</Text>
            <Text style={styles.navSubtitle}>配置输入法样式和功能</Text>
          </View>
        </View>
        <View style={styles.navArrowCircle}>
          <Text style={styles.navArrow}>›</Text>
        </View>
      </Pressable>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  heroBanner: {
    alignItems: 'center',
    paddingTop: 10,
    paddingBottom: 20,
    paddingHorizontal: 12,
  },
  heroTitleRow: {
    marginTop: 14,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    flexWrap: 'wrap',
    gap: 8,
  },
  heroTitle: {
    fontSize: 22,
    fontWeight: '700',
    color: BRAND.ink,
    letterSpacing: -0.3,
  },
  sloganPill: {
    marginTop: 10,
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    backgroundColor: BRAND.card,
    borderWidth: 1,
    borderColor: BRAND.orangeBorder,
    borderRadius: 999,
    paddingVertical: 5.5,
    paddingHorizontal: 14,
    elevation: 1,
    shadowColor: BRAND.orangeIconCore,
    shadowOpacity: 0.08,
    shadowRadius: 6,
    shadowOffset: {width: 0, height: 2},
  },
  sloganDot: {
    width: 5,
    height: 5,
    borderRadius: 2.5,
    backgroundColor: BRAND.orange,
  },
  sloganText: {
    fontSize: 13,
    fontWeight: '500',
    color: BRAND.inkSecondary,
    letterSpacing: 1.4,
  },
  statusCard: {
    ...sharedStyles.card,
    paddingVertical: 14,
    paddingHorizontal: 15,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
  },
  statusLeft: {
    flexDirection: 'row',
    alignItems: 'center',
    flex: 1,
    paddingRight: 12,
    gap: 12,
  },
  statusHalo: {
    width: 24,
    height: 24,
    borderRadius: 12,
    alignItems: 'center',
    justifyContent: 'center',
  },
  statusHaloOk: {backgroundColor: BRAND.successSoft},
  statusHaloPending: {backgroundColor: BRAND.warningSoft},
  statusHaloLoading: {backgroundColor: '#F0EFEA'},
  statusDot: {
    width: 9,
    height: 9,
    borderRadius: 4.5,
  },
  statusDotOk: {backgroundColor: BRAND.success},
  statusDotPending: {backgroundColor: BRAND.warning},
  statusDotLoading: {backgroundColor: BRAND.inkMuted},
  statusTextCol: {flex: 1},
  statusLabel: {
    fontSize: 12,
    color: BRAND.inkMuted,
    marginBottom: 2,
  },
  statusValue: {
    fontSize: 15.5,
    fontWeight: '600',
    color: BRAND.ink,
  },
  refreshBtn: {
    backgroundColor: BRAND.orangeSoft,
    borderWidth: 1,
    borderColor: BRAND.orangeBorder,
    borderRadius: 999,
    paddingVertical: 7,
    paddingHorizontal: 14,
  },
  refreshBtnPressed: {
    backgroundColor: BRAND.orangeSoftPressed,
  },
  refreshBtnText: {
    fontSize: 12.5,
    fontWeight: '600',
    color: BRAND.orangeDeep,
  },
  stepCard: {
    ...sharedStyles.card,
    marginBottom: 12,
    gap: 10,
  },
  stepHeader: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 10,
  },
  stepBadge: {
    width: 26,
    height: 26,
    borderRadius: 9,
    backgroundColor: BRAND.orangeSoft,
    borderWidth: 1,
    borderColor: BRAND.orangeBorder,
    alignItems: 'center',
    justifyContent: 'center',
  },
  stepBadgeHighlight: {
    backgroundColor: BRAND.orange,
    borderColor: BRAND.orange,
  },
  stepBadgeText: {
    fontSize: 13,
    fontWeight: '700',
    color: BRAND.orangeDeep,
  },
  stepBadgeTextHighlight: {
    color: '#FFFFFF',
  },
  stepTitle: {
    fontSize: 16,
    fontWeight: '600',
    color: BRAND.ink,
  },
  stepBody: {
    fontSize: 14,
    color: BRAND.inkSecondary,
    lineHeight: 21,
  },
  stepAction: {
    marginTop: 4,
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
    fontSize: 16,
    fontWeight: '600',
    color: BRAND.ink,
  },
  navSubtitle: {
    fontSize: 13,
    color: BRAND.inkMuted,
    marginTop: 3,
  },
  navArrowCircle: {
    width: 28,
    height: 28,
    borderRadius: 14,
    backgroundColor: BRAND.canvas,
    alignItems: 'center',
    justifyContent: 'center',
  },
  navArrow: {
    fontSize: 19,
    color: BRAND.inkMuted,
    lineHeight: 21,
    fontWeight: '500',
  },
});
