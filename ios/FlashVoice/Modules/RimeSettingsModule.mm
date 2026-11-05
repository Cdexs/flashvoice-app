// FlashVoice iOS: RN 设置桥接实现（App Group 共享存储，键名与 Android 一致）
#import "RimeSettingsModule.h"

static NSString * const kAppGroup = @"group.com.flashvoice.shared";

@implementation RimeSettingsModule

RCT_EXPORT_MODULE(KeyboardSettings)

- (NSDictionary *)constantsToExport {
  return @{};
}

- (NSDictionary<NSString *, id> *)getConstants {
  return @{};
}

RCT_EXPORT_METHOD(getSettings:(RCTPromiseResolveBlock)resolve
                  reject:(RCTPromiseRejectBlock)reject)
{
  NSUserDefaults *d = [[NSUserDefaults alloc] initWithSuiteName:kAppGroup];
  resolve(@{
    @"themeMode": [d stringForKey:@"themeMode"] ?: @"system",
    @"fuzzyEnabled": [d stringArrayForKey:@"fuzzyEnabled"] ?: @[],
    @"haptics": [d objectForKey:@"haptics"] ?: @YES,
    @"sound": [d objectForKey:@"sound"] ?: @NO,
    @"configVersion": [d objectForKey:@"configVersion"] ?: @0,
  });
}

RCT_EXPORT_METHOD(setThemeMode:(NSString *)mode)
{
  NSUserDefaults *d = [[NSUserDefaults alloc] initWithSuiteName:kAppGroup];
  [d setObject:mode forKey:@"themeMode"];
  [self bumpConfigVersion:d];
}

RCT_EXPORT_METHOD(setFuzzyEnabled:(NSArray<NSString *> *)ids)
{
  NSUserDefaults *d = [[NSUserDefaults alloc] initWithSuiteName:kAppGroup];
  [d setObject:ids forKey:@"fuzzyEnabled"];
  [self bumpConfigVersion:d];
}

RCT_EXPORT_METHOD(setHaptics:(BOOL)value)
{
  NSUserDefaults *d = [[NSUserDefaults alloc] initWithSuiteName:kAppGroup];
  [d setBool:value forKey:@"haptics"];
}

RCT_EXPORT_METHOD(setSound:(BOOL)value)
{
  NSUserDefaults *d = [[NSUserDefaults alloc] initWithSuiteName:kAppGroup];
  [d setBool:value forKey:@"sound"];
}

RCT_EXPORT_METHOD(isDefaultIme:(RCTPromiseResolveBlock)resolve
                  reject:(RCTPromiseRejectBlock)reject)
{
  // iOS 无法编程检测当前键盘（方案 R7），由引导页引导用户确认
  resolve(@NO);
}

RCT_EXPORT_METHOD(openImeSettings)
{
  // iOS 没有直达键盘设置的公开 URL；引导页用图文说明
}

RCT_EXPORT_METHOD(getDeployStatus:(RCTPromiseResolveBlock)resolve
                  reject:(RCTPromiseRejectBlock)reject)
{
  NSURL *group = [[NSFileManager defaultManager]
      containerURLForSecurityApplicationGroupIdentifier:kAppGroup];
  NSString *binPath = [group.path
      stringByAppendingPathComponent:@"rime/user/rime_ice.table.bin"];
  resolve(@{
    @"bundledVersion": @"unknown",  // 与主 App 部署器一起完善
    @"dataReady": [[NSFileManager defaultManager] fileExistsAtPath:binPath]
        ? @YES : @NO,
  });
}

#pragma mark - Private

- (void)bumpConfigVersion:(NSUserDefaults *)d {
  NSInteger v = [d integerForKey:@"configVersion"];
  [d setInteger:v + 1 forKey:@"configVersion"];
}

@end
