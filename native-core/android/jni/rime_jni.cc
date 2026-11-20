// FlashVoice RIME JNI 封装
// 桥接 librime C API (rime_api.h, 1.17 结构体风格) 与 Kotlin 类 com.flashvoice.ime.RimeNative
// 桥协议契约见 native-core/protocol/rime-bridge-protocol.md（与 iOS RimeBridge.mm 保持同语义）
#include <jni.h>
#include <rime_api.h>
#include <android/log.h>
#include <cstring>
#include <mutex>
#include <string>
#include <vector>

#define LOG_TAG "FlashVoiceRime"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static RimeApi* rime() { return rime_get_api(); }

// --- UTF-8 -> Java String（完整支持 4 字节序列，如 emoji 候选） ---
static jstring toJString(JNIEnv* env, const char* utf8) {
  if (!utf8) return nullptr;
  std::vector<jchar> out;
  const auto* p = reinterpret_cast<const unsigned char*>(utf8);
  size_t i = 0, n = strlen(utf8);
  out.reserve(n);
  while (i < n) {
    unsigned char c = p[i];
    uint32_t cp = 0;
    int len = 0;
    if (c < 0x80) { cp = c; len = 1; }
    else if ((c >> 5) == 0x6) { cp = c & 0x1F; len = 2; }
    else if ((c >> 4) == 0xE) { cp = c & 0x0F; len = 3; }
    else if ((c >> 3) == 0x1E) { cp = c & 0x07; len = 4; }
    else { cp = 0xFFFD; len = 1; }
    ++i;
    for (int k = 1; k < len && i < n; ++k, ++i) {
      cp = (cp << 6) | (p[i] & 0x3F);
    }
    if (cp >= 0x10000) {
      cp -= 0x10000;
      out.push_back(static_cast<jchar>(0xD800 + (cp >> 10)));
      out.push_back(static_cast<jchar>(0xDC00 + (cp & 0x3FF)));
    } else {
      out.push_back(static_cast<jchar>(cp));
    }
  }
  return env->NewString(out.data(), static_cast<jsize>(out.size()));
}

static std::string toStdString(JNIEnv* env, jstring s) {
  if (!s) return {};
  const char* chars = env->GetStringUTFChars(s, nullptr);
  std::string out(chars ? chars : "");
  if (chars) env->ReleaseStringUTFChars(s, chars);
  return out;
}

// 每次按键都会走 nativeGetContext/nativeGetStatus，FindClass/GetMethodID 是昂贵的
// 字符串查找。这里在首次使用时把类引用（GlobalRef，进程内有效）和方法 ID 缓存下来，
// 后续调用只有 NewObject/NewObjectArray 的开销。
namespace {

struct JavaRefs {
  jclass ctxClass = nullptr;
  jmethodID ctxCtor = nullptr;
  jclass statusClass = nullptr;
  jmethodID statusCtor = nullptr;
  jclass stringClass = nullptr;
  bool ready = false;
};

JavaRefs g_refs;
std::mutex g_refsMutex;

bool ensureJavaRefs(JNIEnv* env) {
  if (g_refs.ready) return true;
  std::lock_guard<std::mutex> guard(g_refsMutex);
  if (g_refs.ready) return true;

  jclass ctx = env->FindClass("com/flashvoice/ime/RimeContextData");
  if (!ctx) goto fail;
  g_refs.ctxCtor = env->GetMethodID(ctx, "<init>",
      "(Ljava/lang/String;[Ljava/lang/String;IIZI)V");
  if (!g_refs.ctxCtor) {
    env->DeleteLocalRef(ctx);
    goto fail;
  }
  g_refs.ctxClass = static_cast<jclass>(env->NewGlobalRef(ctx));
  env->DeleteLocalRef(ctx);

  {
    jclass st = env->FindClass("com/flashvoice/ime/RimeStatusData");
    if (!st) goto fail;
    g_refs.statusCtor = env->GetMethodID(st, "<init>", "(Ljava/lang/String;ZZZ)V");
    if (!g_refs.statusCtor) {
      env->DeleteLocalRef(st);
      goto fail;
    }
    g_refs.statusClass = static_cast<jclass>(env->NewGlobalRef(st));
    env->DeleteLocalRef(st);
  }

  {
    jclass str = env->FindClass("java/lang/String");
    if (!str) goto fail;
    g_refs.stringClass = static_cast<jclass>(env->NewGlobalRef(str));
    env->DeleteLocalRef(str);
  }

  g_refs.ready = true;
  return true;

fail:
  // FindClass 失败会挂起一个异常；清掉并让调用方走空状态，而不是把异常抛回 Java。
  env->ExceptionClear();
  LOGE("ensureJavaRefs failed");
  return false;
}

}  // namespace

static bool cacheClasses(JNIEnv* env) { return ensureJavaRefs(env); }

extern "C" {

// ---- 初始化 ----

JNIEXPORT jboolean JNICALL
Java_com_flashvoice_ime_RimeNative_nativeSetup(
    JNIEnv* env, jobject, jstring sharedDataDir, jstring userDataDir,
    jstring logDir, jstring prebuiltDir) {
  if (!cacheClasses(env)) {
    LOGE("cacheClasses failed");
    return JNI_FALSE;
  }
  RIME_STRUCT(RimeTraits, traits);
  std::string shared = toStdString(env, sharedDataDir);
  std::string user = toStdString(env, userDataDir);
  std::string log = toStdString(env, logDir);
  std::string prebuilt = toStdString(env, prebuiltDir);
  traits.shared_data_dir = shared.c_str();
  traits.user_data_dir = user.c_str();
  traits.log_dir = log.c_str();
  traits.prebuilt_data_dir = prebuilt.c_str();
  traits.distribution_name = "FlashVoice";
  traits.distribution_code_name = "flashvoice";
  traits.distribution_version = "0.1.0";
  traits.app_name = "com.flashvoice.ime";
  rime()->setup(&traits);
  rime()->initialize(&traits);
  LOGI("RimeInitialize done, maintenance_mode=%d",
       rime()->is_maintenance_mode() ? 1 : 0);
  return rime()->is_maintenance_mode() ? JNI_FALSE : JNI_TRUE;
}

JNIEXPORT jboolean JNICALL
Java_com_flashvoice_ime_RimeNative_nativeStartMaintenance(
    JNIEnv*, jobject, jboolean fullCheck) {
  return rime()->start_maintenance(fullCheck ? True : False) == True
             ? JNI_TRUE
             : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_flashvoice_ime_RimeNative_nativeJoinMaintenanceThread(
    JNIEnv*, jobject) {
  rime()->join_maintenance_thread();
  return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_flashvoice_ime_RimeNative_nativeFinalize(JNIEnv*, jobject) {
  rime()->finalize();
}

// ---- 会话 ----

JNIEXPORT jlong JNICALL
Java_com_flashvoice_ime_RimeNative_nativeCreateSession(JNIEnv*, jobject) {
  RimeSessionId sid = rime()->create_session();
  LOGI("create_session -> %zu", (size_t)sid);
  return (jlong)sid;
}

JNIEXPORT void JNICALL
Java_com_flashvoice_ime_RimeNative_nativeDestroySession(
    JNIEnv*, jobject, jlong session) {
  rime()->destroy_session((RimeSessionId)session);
}

// ---- 输入 ----

JNIEXPORT jboolean JNICALL
Java_com_flashvoice_ime_RimeNative_nativeProcessKey(
    JNIEnv*, jobject, jlong session, jint keysym, jint mask) {
  return rime()->process_key((RimeSessionId)session, keysym, mask) == True
             ? JNI_TRUE
             : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_flashvoice_ime_RimeNative_nativeClearComposition(
    JNIEnv*, jobject, jlong session) {
  rime()->clear_composition((RimeSessionId)session);
}

JNIEXPORT jboolean JNICALL
Java_com_flashvoice_ime_RimeNative_nativeSelectCandidate(
    JNIEnv*, jobject, jlong session, jint index) {
  return rime()->select_candidate_on_current_page((RimeSessionId)session,
                                                  (size_t)index) == True
             ? JNI_TRUE
             : JNI_FALSE;
}

// 全局序号选词：展开面板会跨页展示全部候选
JNIEXPORT jboolean JNICALL
Java_com_flashvoice_ime_RimeNative_nativeSelectCandidateGlobal(
    JNIEnv*, jobject, jlong session, jint index) {
  return rime()->select_candidate((RimeSessionId)session, (size_t)index) == True
             ? JNI_TRUE
             : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL
Java_com_flashvoice_ime_RimeNative_nativeChangePage(
    JNIEnv*, jobject, jlong session, jboolean backward) {
  return rime()->change_page((RimeSessionId)session,
                             backward ? True : False) == True
             ? JNI_TRUE
             : JNI_FALSE;
}

// 按全局序号 [start, start+limit) 只读迭代候选：不翻页、不改 selected_index、不触发 Compose/paging
JNIEXPORT jobjectArray JNICALL
Java_com_flashvoice_ime_RimeNative_nativeGetCandidates(
    JNIEnv* env, jobject, jlong session, jint start, jint limit) {
  if (!ensureJavaRefs(env) || start < 0 || limit <= 0) return nullptr;
  RimeCandidateListIterator it = {};
  if (rime()->candidate_list_from_index((RimeSessionId)session, &it,
                                         (int)start) != True) {
    return env->NewObjectArray(0, g_refs.stringClass, nullptr);
  }
  std::vector<std::string> texts;
  texts.reserve((size_t)limit);
  while ((int)texts.size() < (int)limit &&
         rime()->candidate_list_next(&it) == True) {
    texts.emplace_back(it.candidate.text ? it.candidate.text : "");
  }
  rime()->candidate_list_end(&it);
  jobjectArray arr =
      env->NewObjectArray((jsize)texts.size(), g_refs.stringClass, nullptr);
  for (jsize i = 0; i < (jsize)texts.size(); ++i) {
    jstring s = toJString(env, texts[i].c_str());
    env->SetObjectArrayElement(arr, i, s);
    if (s) env->DeleteLocalRef(s);
  }
  return arr;
}

// ---- 状态 ----

JNIEXPORT jstring JNICALL
Java_com_flashvoice_ime_RimeNative_nativePeekCommit(JNIEnv* env, jobject,
                                                    jlong session) {
  RIME_STRUCT(RimeCommit, commit);
  if (rime()->get_commit((RimeSessionId)session, &commit) != True)
    return nullptr;
  if (!commit.text) {
    rime()->free_commit(&commit);
    return nullptr;
  }
  jstring result = toJString(env, commit.text);
  rime()->free_commit(&commit);
  return result;
}

JNIEXPORT jobject JNICALL
Java_com_flashvoice_ime_RimeNative_nativeGetContext(JNIEnv* env, jobject,
                                                    jlong session) {
  if (!ensureJavaRefs(env)) return nullptr;
  RIME_STRUCT(RimeContext, ctx);
  if (rime()->get_context((RimeSessionId)session, &ctx) != True)
    return nullptr;
  const char* preedit = ctx.composition.preedit ? ctx.composition.preedit : "";
  int num = ctx.menu.num_candidates;
  jobjectArray candidates =
      env->NewObjectArray(num > 0 ? num : 0, g_refs.stringClass, nullptr);
  for (int i = 0; i < num; ++i) {
    jstring text = toJString(env, ctx.menu.candidates[i].text);
    env->SetObjectArrayElement(candidates, i, text);
    if (text) env->DeleteLocalRef(text);
  }
  jstring preeditStr = toJString(env, preedit);
  jobject result = env->NewObject(
      g_refs.ctxClass, g_refs.ctxCtor,
      preeditStr, candidates,
      (jint)ctx.menu.highlighted_candidate_index, (jint)ctx.menu.page_no,
      ctx.menu.is_last_page ? JNI_TRUE : JNI_FALSE,
      (jint)ctx.menu.page_size);
  if (preeditStr) env->DeleteLocalRef(preeditStr);
  env->DeleteLocalRef(candidates);
  rime()->free_context(&ctx);
  return result;
}

JNIEXPORT jobject JNICALL
Java_com_flashvoice_ime_RimeNative_nativeGetStatus(JNIEnv* env, jobject,
                                                   jlong session) {
  if (!ensureJavaRefs(env)) return nullptr;
  RIME_STRUCT(RimeStatus, status);
  if (rime()->get_status((RimeSessionId)session, &status) != True)
    return nullptr;
  jstring schemaId = toJString(env, status.schema_id);
  jobject result = env->NewObject(
      g_refs.statusClass, g_refs.statusCtor,
      schemaId,
      status.is_ascii_mode ? JNI_TRUE : JNI_FALSE,
      status.is_composing ? JNI_TRUE : JNI_FALSE,
      status.is_disabled ? JNI_TRUE : JNI_FALSE);
  if (schemaId) env->DeleteLocalRef(schemaId);
  rime()->free_status(&status);
  return result;
}

// ---- 选项 ----

JNIEXPORT void JNICALL
Java_com_flashvoice_ime_RimeNative_nativeSetOption(
    JNIEnv* env, jobject, jlong session, jstring option, jboolean value) {
  std::string name = toStdString(env, option);
  rime()->set_option((RimeSessionId)session, name.c_str(),
                     value ? True : False);
}

JNIEXPORT jboolean JNICALL
Java_com_flashvoice_ime_RimeNative_nativeGetOption(
    JNIEnv* env, jobject, jlong session, jstring option) {
  std::string name = toStdString(env, option);
  return rime()->get_option((RimeSessionId)session, name.c_str()) == True
             ? JNI_TRUE
             : JNI_FALSE;
}

}  // extern "C"
