// FlashVoice iOS: librime 桥接（Obj-C++）
// 与 Android 的 native-core/android/jni/rime_jni.cc 保持同语义桥协议
// （native-core/protocol/rime-bridge-protocol.md）
#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@interface FVRimeContext : NSObject
@property (nonatomic, copy) NSString *input;
@property (nonatomic, copy) NSArray<NSString *> *candidates;
@property (nonatomic, assign) NSInteger highlighted;
@property (nonatomic, assign) NSInteger pageNo;
@property (nonatomic, assign) BOOL isLastPage;
@property (nonatomic, assign) BOOL composing;
@end

@interface RimeBridge : NSObject

/// 设置目录并初始化（对应 nativeSetup）。sharedData 可只读（bundle 内）。
- (BOOL)setupWithSharedDataDir:(NSString *)sharedDataDir
                  userDataDir:(NSString *)userDataDir
                       logDir:(NSString *)logDir;

- (BOOL)startMaintenance:(BOOL)fullCheck;
- (BOOL)joinMaintenanceThread;

- (int64_t)createSession;
- (void)destroySession:(int64_t)session;
- (BOOL)processKey:(int)keysym mask:(int)mask session:(int64_t)session;
- (void)clearComposition:(int64_t)session;
- (BOOL)selectCandidate:(NSInteger)index session:(int64_t)session;
- (BOOL)changePageBackward:(BOOL)backward session:(int64_t)session;

/// 取走 commit buffer（有则返回并清空，无则 nil）
- (nullable NSString *)peekCommit:(int64_t)session;
- (nullable FVRimeContext *)contextForSession:(int64_t)session;
- (void)setOption:(NSString *)name value:(BOOL)value session:(int64_t)session;

@end

NS_ASSUME_NONNULL_END
