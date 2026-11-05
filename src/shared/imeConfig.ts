/**
 * 共享配置加载（单一事实源 = shared/ime-config/*.json，双端共用）。
 * Android 键盘原生层读同一份文件的 assets 副本；iOS 读 bundle 副本。
 */
import defaults from '../../shared/ime-config/settings-defaults.json';
import theme from '../../shared/ime-config/theme.json';

export interface FuzzyPair {
  id: string;
  label: string;
  rules: string[];
}

export const FUZZY_PAIRS = defaults.fuzzyPairs as FuzzyPair[];

export type ThemeMode = 'system' | 'light' | 'dark';

export const THEME_COLORS = theme;
