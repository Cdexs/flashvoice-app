// FlashVoice iOS: librime 桥接实现（Obj-C++，Swift 经桥接头调用）
// 与 Android JNI 版保持同语义；librime 1.17 结构体风格 API（rime_get_api()）
// UTF-8 -> NSString 由 NSString 内建处理（无 Android 的 modified-UTF8 问题）
#import "RimeBridge.h"
#import "rime_api.h"

@implementation FVRimeContext
@end

@implementation RimeBridge {
  BOOL _initialized;
}

- (RimeApi *)api {
  return rime_get_api();
}

- (BOOL)setupWithSharedDataDir:(NSString *)sharedDataDir
                  userDataDir:(NSString *)userDataDir
                       logDir:(NSString *)logDir {
  if (_initialized) return YES;
  RIME_STRUCT(RimeTraits, traits);
  traits.shared_data_dir = sharedDataDir.UTF8String;
  traits.user_data_dir = userDataDir.UTF8String;
  traits.log_dir = logDir.UTF8String;
  // prebuilt 与 shared 相同（暂无离线预编译产物，后续引入时独立目录）
  traits.prebuilt_data_dir = sharedDataDir.UTF8String;
  traits.distribution_name = "FlashVoice";
  traits.distribution_code_name = "flashvoice";
  traits.distribution_version = "0.1.0";
  traits.app_name = "com.flashvoice.ios";
  RimeApi *api = [self api];
  api->setup(&traits);
  api->initialize(&traits);
  _initialized = YES;
  return YES;
}

- (BOOL)startMaintenance:(BOOL)fullCheck {
  return [self api]->start_maintenance(fullCheck ? True : False) == True;
}

- (BOOL)joinMaintenanceThread {
  [self api]->join_maintenance_thread();
  return YES;
}

- (int64_t)createSession {
  return (int64_t)[self api]->create_session();
}

- (void)destroySession:(int64_t)session {
  [self api]->destroy_session((RimeSessionId)session);
}

- (BOOL)processKey:(int)keysym mask:(int)mask session:(int64_t)session {
  return [self api]->process_key((RimeSessionId)session, keysym, mask) == True;
}

- (void)clearComposition:(int64_t)session {
  [self api]->clear_composition((RimeSessionId)session);
}

- (BOOL)selectCandidate:(NSInteger)index session:(int64_t)session {
  return [self api]->select_candidate_on_current_page((RimeSessionId)session,
                                                      (size_t)index) == True;
}

- (BOOL)changePageBackward:(BOOL)backward session:(int64_t)session {
  return [self api]->change_page((RimeSessionId)session,
                                 backward ? True : False) == True;
}

- (nullable NSString *)peekCommit:(int64_t)session {
  RIME_STRUCT(RimeCommit, commit);
  if ([self api]->get_commit((RimeSessionId)session, &commit) != True)
    return nil;
  if (!commit.text) return nil;
  NSString *result = [NSString stringWithUTF8String:commit.text];
  [self api]->free_commit(&commit);
  return result;
}

- (nullable FVRimeContext *)contextForSession:(int64_t)session {
  RIME_STRUCT(RimeContext, ctx);
  if ([self api]->get_context((RimeSessionId)session, &ctx) != True)
    return nil;
  FVRimeContext *out = [FVRimeContext new];
  out.input = ctx.composition.preedit
                  ? [NSString stringWithUTF8String:ctx.composition.preedit]
                  : @"";
  NSUInteger n = ctx.menu.num_candidates > 0 ? ctx.menu.num_candidates : 0;
  NSMutableArray<NSString *> *cands = [NSMutableArray arrayWithCapacity:n];
  for (NSUInteger i = 0; i < n; ++i) {
    if (ctx.menu.candidates[i].text) {
      [cands addObject:[NSString stringWithUTF8String:ctx.menu.candidates[i].text]];
    }
  }
  out.candidates = cands;
  out.highlighted = ctx.menu.highlighted_candidate_index;
  out.pageNo = ctx.menu.page_no;
  out.isLastPage = ctx.menu.is_last_page == True;
  RIME_STRUCT(RimeStatus, status);
  out.composing = NO;
  if ([self api]->get_status((RimeSessionId)session, &status) == True) {
    out.composing = status.is_composing == True;
    [self api]->free_status(&status);
  }
  [self api]->free_context(&ctx);
  return out;
}

- (void)setOption:(NSString *)name value:(BOOL)value session:(int64_t)session {
  [self api]->set_option((RimeSessionId)session, name.UTF8String,
                         value ? True : False);
}

@end
