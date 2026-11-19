import React from 'react';
import {
  Image,
  NativeModules,
  Pressable,
  StyleSheet,
  Text,
  View,
  type ImageSourcePropType,
} from 'react-native';

export const APP_ICON: ImageSourcePropType = require('../assets/app-icon.png');

/** 飞音输入法统一高端视觉设计规范（Warm Titanium & Flame Orange） */
export const BRAND = {
  canvas: '#F7F6F4',
  card: '#FFFFFF',
  cardMuted: '#FAF9F7',
  cardBorder: '#EAE6DF',
  divider: '#F0EDE6',
  orange: '#FF7A1A',
  orangeDeep: '#E25D00',
  orangeIconCore: '#FA6805',
  orangeSoft: '#FFF3E8',
  orangeSoftPressed: '#FFE6CF',
  orangeBorder: '#FFD8B8',
  orangeTint: '#FFF9F3',
  orangeTrack: '#FFD2AD',
  trackOff: '#DCD9D2',
  ink: '#14161A',
  inkSecondary: '#4F5663',
  inkMuted: '#858B97',
  success: '#16A34A',
  successSoft: '#ECFDF5',
  successBorder: '#BBF7D0',
  warning: '#D97706',
  warningSoft: '#FFF7ED',
  warningBorder: '#FED7AA',
  rippleNeutral: '#ECE8E1',
} as const;

export const SLOGAN_TEXT = '释放双手 声音驱动世界';
export const APP_DISPLAY_NAME = '飞音输入法Android版';

export async function fetchAppVersion(): Promise<string> {
  try {
    const mod = NativeModules.KeyboardSettings as
      | {getAppVersion?: () => Promise<string>}
      | undefined;
    const ver = await mod?.getAppVersion?.();
    if (typeof ver === 'string' && ver.trim().length > 0) {
      return ver.trim();
    }
  } catch {
    // 桥接未就绪或非 Android 环境走基准版本号兜底
  }
  return '0.1';
}

export function formatVersionTag(ver: string): string {
  const clean = ver.trim();
  return clean.startsWith('v') || clean.startsWith('V') ? clean : `v${clean}`;
}

export function VersionPill({version}: {version: string}) {
  return (
    <View style={ui.versionPill}>
      <Text style={ui.versionPillText}>{formatVersionTag(version)}</Text>
    </View>
  );
}

export function BrandIcon({size = 64}: {size?: number}) {
  const radius = Math.round(size * 0.24);
  return (
    <View
      style={[
        ui.iconShadowWrap,
        {
          width: size,
          height: size,
          borderRadius: radius,
        },
      ]}>
      <Image
        source={APP_ICON}
        style={{width: size, height: size, borderRadius: radius}}
        resizeMode="cover"
      />
    </View>
  );
}

export type GlyphKind =
  | 'keypad'
  | 'palette'
  | 'letter'
  | 'fuzzy'
  | 'spark'
  | 'haptic'
  | 'sound'
  | 'flashAsr'
  | 'cloudAsr'
  | 'engine';

/** 纯几何精细功能图标徽章（与 #FA6805 主视觉统一） */
export function FeatureGlyph({kind}: {kind: GlyphKind}) {
  return (
    <View style={ui.glyphBox}>
      {kind === 'keypad' && (
        <View style={ui.keypadWrap}>
          <View style={ui.keypadRow}>
            <View style={ui.keyDot} />
            <View style={ui.keyDot} />
            <View style={ui.keyDot} />
          </View>
          <View style={ui.keypadRow}>
            <View style={ui.keyDot} />
            <View style={ui.keyDot} />
            <View style={ui.keyDot} />
          </View>
          <View style={ui.keypadSpace} />
        </View>
      )}
      {kind === 'palette' && (
        <View style={ui.paletteWrap}>
          <View style={ui.paletteRing} />
          <View style={ui.paletteDot} />
        </View>
      )}
      {kind === 'letter' && (
        <View style={ui.letterWrap}>
          <Text style={ui.letterGlyphText}>A</Text>
          <View style={ui.letterBaseBar} />
        </View>
      )}
      {kind === 'fuzzy' && (
        <View style={ui.fuzzyWrap}>
          <View style={[ui.fuzzyBar, {width: 15}]} />
          <View style={[ui.fuzzyBar, {width: 11, backgroundColor: BRAND.ink}]} />
        </View>
      )}
      {kind === 'spark' && (
        <View style={ui.sparkWrap}>
          <View style={ui.sparkDiamond} />
          <View style={ui.sparkDot} />
        </View>
      )}
      {kind === 'haptic' && (
        <View style={ui.hapticWrap}>
          <View style={ui.hapticSideBar} />
          <View style={ui.hapticCore} />
          <View style={ui.hapticSideBar} />
        </View>
      )}
      {kind === 'sound' && (
        <View style={ui.soundWrap}>
          <View style={[ui.soundBar, {height: 6}]} />
          <View style={[ui.soundBar, {height: 13, backgroundColor: BRAND.ink}]} />
          <View style={[ui.soundBar, {height: 9}]} />
        </View>
      )}
      {kind === 'flashAsr' && (
        <View style={ui.soundWrap}>
          <View style={[ui.soundBar, {height: 7}]} />
          <View style={[ui.soundBar, {height: 14}]} />
          <View style={[ui.soundBar, {height: 10}]} />
          <View style={[ui.soundBar, {height: 6}]} />
        </View>
      )}
      {kind === 'cloudAsr' && (
        <View style={ui.cloudWrap}>
          <View style={ui.cloudTop} />
          <View style={ui.cloudBase} />
        </View>
      )}
      {kind === 'engine' && (
        <View style={ui.engineOuter}>
          <View style={ui.engineInner} />
        </View>
      )}
    </View>
  );
}

export function SubPageHeader({
  title,
  onBack,
}: {
  title: string;
  onBack: () => void;
}) {
  return (
    <View style={ui.subHeaderRow}>
      <Pressable
        onPress={onBack}
        android_ripple={{color: BRAND.orangeSoftPressed}}
        style={({pressed}) => [
          ui.backPill,
          pressed && ui.backPillPressed,
        ]}>
        <Text style={ui.backPillText}>‹ 返回</Text>
      </Pressable>
      <Text style={ui.subHeaderTitle}>{title}</Text>
    </View>
  );
}

export function BrandButton({
  title,
  onPress,
  variant = 'primary',
}: {
  title: string;
  onPress: () => void;
  variant?: 'primary' | 'secondary';
}) {
  const isPrimary = variant === 'primary';
  return (
    <Pressable
      onPress={onPress}
      android_ripple={{
        color: isPrimary ? '#D85800' : BRAND.orangeSoftPressed,
      }}
      style={({pressed}) => [
        isPrimary ? ui.primaryBtn : ui.secondaryBtn,
        pressed && (isPrimary ? ui.primaryBtnPressed : ui.secondaryBtnPressed),
      ]}>
      <Text style={isPrimary ? ui.primaryBtnText : ui.secondaryBtnText}>
        {title}
      </Text>
    </Pressable>
  );
}

export function SectionEyebrow({title}: {title: string}) {
  return <Text style={ui.sectionEyebrow}>{title}</Text>;
}

export const sharedStyles = StyleSheet.create({
  scroll: {
    flexGrow: 1,
    backgroundColor: BRAND.canvas,
  },
  container: {
    paddingHorizontal: 18,
    paddingTop: 22,
    paddingBottom: 44,
  },
  card: {
    backgroundColor: BRAND.card,
    borderRadius: 20,
    padding: 16,
    borderWidth: 1,
    borderColor: BRAND.cardBorder,
    elevation: 1.5,
    shadowColor: '#14161A',
    shadowOpacity: 0.04,
    shadowRadius: 8,
    shadowOffset: {width: 0, height: 2},
  },
  navGroup: {
    gap: 10,
  },
  navCard: {
    backgroundColor: BRAND.card,
    borderRadius: 18,
    paddingVertical: 14,
    paddingHorizontal: 15,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    borderWidth: 1,
    borderColor: BRAND.cardBorder,
    elevation: 1.5,
    shadowColor: '#14161A',
    shadowOpacity: 0.04,
    shadowRadius: 8,
    shadowOffset: {width: 0, height: 2},
  },
  navCardPressed: {
    backgroundColor: BRAND.orangeTint,
  },
  innerDivider: {
    height: 1,
    backgroundColor: BRAND.divider,
    marginVertical: 11,
  },
});

const ui = StyleSheet.create({
  versionPill: {
    backgroundColor: BRAND.orangeSoft,
    borderWidth: 1,
    borderColor: BRAND.orangeBorder,
    borderRadius: 999,
    paddingHorizontal: 9,
    paddingVertical: 2.5,
  },
  versionPillText: {
    fontSize: 11.5,
    fontWeight: '700',
    color: BRAND.orangeDeep,
    letterSpacing: 0.2,
  },
  iconShadowWrap: {
    backgroundColor: BRAND.orangeIconCore,
    elevation: 6,
    shadowColor: BRAND.orangeIconCore,
    shadowOpacity: 0.28,
    shadowRadius: 10,
    shadowOffset: {width: 0, height: 4},
  },
  glyphBox: {
    width: 36,
    height: 36,
    borderRadius: 11,
    backgroundColor: BRAND.orangeSoft,
    borderWidth: 1,
    borderColor: '#FFE4CC',
    alignItems: 'center',
    justifyContent: 'center',
  },
  keypadWrap: {
    gap: 2.5,
    alignItems: 'center',
  },
  keypadRow: {
    flexDirection: 'row',
    gap: 2.5,
  },
  keyDot: {
    width: 3.5,
    height: 3.5,
    borderRadius: 1,
    backgroundColor: BRAND.orangeDeep,
  },
  keypadSpace: {
    width: 13,
    height: 3,
    borderRadius: 1.5,
    backgroundColor: BRAND.ink,
  },
  paletteWrap: {
    width: 18,
    height: 18,
    alignItems: 'center',
    justifyContent: 'center',
  },
  paletteRing: {
    width: 16,
    height: 16,
    borderRadius: 8,
    borderWidth: 2,
    borderColor: BRAND.orange,
  },
  paletteDot: {
    position: 'absolute',
    width: 6,
    height: 6,
    borderRadius: 3,
    backgroundColor: BRAND.ink,
  },
  letterWrap: {
    alignItems: 'center',
    justifyContent: 'center',
  },
  letterGlyphText: {
    fontSize: 13,
    fontWeight: '800',
    color: BRAND.ink,
    lineHeight: 15,
  },
  letterBaseBar: {
    width: 12,
    height: 2,
    borderRadius: 1,
    backgroundColor: BRAND.orange,
    marginTop: 1,
  },
  fuzzyWrap: {
    gap: 3.5,
    alignItems: 'flex-start',
  },
  fuzzyBar: {
    height: 3,
    borderRadius: 1.5,
    backgroundColor: BRAND.orange,
  },
  sparkWrap: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 2,
  },
  sparkDiamond: {
    width: 10,
    height: 10,
    borderRadius: 2.5,
    backgroundColor: BRAND.orange,
    transform: [{rotate: '45deg'}],
  },
  sparkDot: {
    width: 4,
    height: 4,
    borderRadius: 2,
    backgroundColor: BRAND.ink,
    marginTop: -6,
  },
  hapticWrap: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 2.5,
  },
  hapticSideBar: {
    width: 2,
    height: 8,
    borderRadius: 1,
    backgroundColor: BRAND.ink,
  },
  hapticCore: {
    width: 8,
    height: 13,
    borderRadius: 3,
    borderWidth: 2,
    borderColor: BRAND.orange,
  },
  soundWrap: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 2,
  },
  soundBar: {
    width: 2.4,
    borderRadius: 1.2,
    backgroundColor: BRAND.orange,
  },
  cloudWrap: {
    alignItems: 'center',
    justifyContent: 'center',
    marginTop: 1,
  },
  cloudTop: {
    width: 9,
    height: 6,
    borderTopLeftRadius: 5,
    borderTopRightRadius: 5,
    backgroundColor: BRAND.orange,
    marginBottom: -2,
  },
  cloudBase: {
    width: 16,
    height: 7,
    borderRadius: 3.5,
    backgroundColor: BRAND.ink,
  },
  engineOuter: {
    width: 14,
    height: 14,
    borderRadius: 4,
    borderWidth: 1.8,
    borderColor: BRAND.ink,
    alignItems: 'center',
    justifyContent: 'center',
  },
  engineInner: {
    width: 6,
    height: 6,
    borderRadius: 1.5,
    backgroundColor: BRAND.orange,
  },
  subHeaderRow: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 12,
    marginBottom: 14,
  },
  backPill: {
    paddingVertical: 7,
    paddingHorizontal: 13,
    borderRadius: 999,
    backgroundColor: BRAND.card,
    borderWidth: 1,
    borderColor: BRAND.cardBorder,
    elevation: 1,
  },
  backPillPressed: {
    backgroundColor: BRAND.orangeSoft,
    borderColor: BRAND.orangeBorder,
  },
  backPillText: {
    fontSize: 13.5,
    fontWeight: '600',
    color: BRAND.orangeDeep,
  },
  subHeaderTitle: {
    fontSize: 21,
    fontWeight: '700',
    color: BRAND.ink,
    letterSpacing: -0.2,
  },
  primaryBtn: {
    backgroundColor: BRAND.orange,
    borderRadius: 14,
    paddingVertical: 13,
    paddingHorizontal: 16,
    alignItems: 'center',
    justifyContent: 'center',
    elevation: 3,
    shadowColor: BRAND.orangeIconCore,
    shadowOpacity: 0.25,
    shadowRadius: 8,
    shadowOffset: {width: 0, height: 3},
  },
  primaryBtnPressed: {
    backgroundColor: BRAND.orangeDeep,
  },
  primaryBtnText: {
    fontSize: 15,
    fontWeight: '700',
    color: '#FFFFFF',
    letterSpacing: 0.2,
  },
  secondaryBtn: {
    backgroundColor: BRAND.orangeSoft,
    borderWidth: 1,
    borderColor: BRAND.orangeBorder,
    borderRadius: 14,
    paddingVertical: 12,
    paddingHorizontal: 16,
    alignItems: 'center',
    justifyContent: 'center',
  },
  secondaryBtnPressed: {
    backgroundColor: BRAND.orangeSoftPressed,
  },
  secondaryBtnText: {
    fontSize: 14.5,
    fontWeight: '600',
    color: BRAND.orangeDeep,
  },
  sectionEyebrow: {
    fontSize: 12.5,
    fontWeight: '700',
    color: BRAND.inkMuted,
    marginTop: 20,
    marginBottom: 9,
    marginLeft: 4,
    letterSpacing: 0.6,
  },
});
