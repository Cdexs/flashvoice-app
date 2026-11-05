import React, {useCallback, useEffect, useRef, useState} from 'react';
import {
  Button,
  NativeModules,
  PermissionsAndroid,
  Platform,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  View,
} from 'react-native';
import {AudioSession} from '@livekit/react-native';
import {Room, RoomEvent, type RemoteParticipant} from 'livekit-client';

const {KeyboardSettings} = NativeModules as {
  KeyboardSettings: {
    getVoiceConfig(): Promise<{gatewayUrl: string; hasToken: boolean}>;
  };
};

type LogLine = {time: string; kind: 'info' | 'partial' | 'final' | 'error'; text: string};

/**
 * 语音输入测试页（P2-M2，Android 侧）：
 * 与键盘同一网关契约（docs/phase2-plan.md §2），用于联调
 * LiveKit → ASR 网关链路；键盘侧 voice 直接复用同一配置。
 */
export default function VoiceTestScreen({onBack}: {onBack: () => void}) {
  const [url, setUrl] = useState('');
  const [token, setToken] = useState('');
  const [connected, setConnected] = useState(false);
  const [logs, setLogs] = useState<LogLine[]>([]);
  const roomRef = useRef<Room | null>(null);

  const log = useCallback((kind: LogLine['kind'], text: string) => {
    const time = new Date().toLocaleTimeString();
    setLogs(prev => [{time, kind, text}, ...prev].slice(0, 100));
  }, []);

  useEffect(() => {
    KeyboardSettings.getVoiceConfig()
      .then(v => {
        setUrl(v.gatewayUrl ?? '');
        log('info', v.hasToken ? '已加载网关配置（Token 已设置）' : '尚未设置 Token');
      })
      .catch(() => log('error', '读取语音配置失败'));
    return () => {
      roomRef.current?.disconnect();
      roomRef.current = null;
      AudioSession.stopAudioSession();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const disconnect = useCallback(() => {
    roomRef.current?.disconnect();
    roomRef.current = null;
    setConnected(false);
    log('info', '已断开');
  }, [log]);

  const connect = useCallback(async () => {
    if (connected) {
      disconnect();
      return;
    }
    if (!url.trim() || !token.trim()) {
      log('error', '请先填写网关地址与 Token');
      return;
    }
    if (Platform.OS === 'android') {
      const granted = await PermissionsAndroid.request(
        PermissionsAndroid.PERMISSIONS.RECORD_AUDIO,
        {title: '麦克风权限', message: '语音输入需要使用麦克风', buttonPositive: '允许'},
      );
      if (granted !== PermissionsAndroid.RESULTS.GRANTED) {
        log('error', '麦克风权限被拒绝');
        return;
      }
    }
    try {
      await AudioSession.startAudioSession();
      const room = new Room();
      roomRef.current = room;
      room.on(RoomEvent.DataReceived, (payload, participant?: RemoteParticipant) => {
        try {
          const decoder = (globalThis as {TextDecoder?: new () => {decode(b: Uint8Array): string}})
            .TextDecoder;
          const text = decoder
            ? new decoder().decode(payload)
            : String.fromCharCode(...payload); // 兜底（registerGlobals 后必有 TextDecoder）
          const msg = JSON.parse(text);
          if (msg.type === 'asr.partial') {
            log('partial', msg.text ?? '');
          } else if (msg.type === 'asr.final') {
            log('final', msg.text ?? '');
          } else if (msg.type === 'asr.error') {
            log('error', msg.message ?? '网关错误');
          }
        } catch {
          log('error', `非契约消息 from ${participant?.identity ?? '?'}`);
        }
      });
      room.on(RoomEvent.Disconnected, () => {
        setConnected(false);
        log('info', '房间已断开');
      });
      await room.connect(url.trim(), token.trim(), {autoSubscribe: false});
      await room.localParticipant.setMicrophoneEnabled(true);
      setConnected(true);
      log('info', '已连接并发布麦克风流，开始说话…');
    } catch (e) {
      log('error', `连接失败：${(e as Error).message}`);
      AudioSession.stopAudioSession();
    }
  }, [connected, disconnect, log, token, url]);

  return (
    <ScrollView style={styles.scroll} contentContainerStyle={styles.container}>
      <View style={styles.headerRow}>
        <Button title="← 返回" onPress={onBack} />
        <Text style={styles.title}>语音输入测试</Text>
      </View>

      <View style={styles.card}>
        <TextInput
          style={styles.input}
          value={url}
          onChangeText={setUrl}
          placeholder="wss://your-livekit-server"
          autoCapitalize="none"
        />
        <TextInput
          style={styles.input}
          value={token}
          onChangeText={setToken}
          placeholder="LiveKit Access Token（JWT）"
          autoCapitalize="none"
          secureTextEntry
          multiline
        />
        <Button
          title={connected ? '停止' : '连接并开始'}
          onPress={connect}
        />
      </View>

      <View style={styles.card}>
        {logs.length === 0 && <Text style={styles.hint}>暂无消息（连接后网关消息显示在这里）</Text>}
        {logs.map((l, i) => (
          <Text
            key={`${l.time}-${i}`}
            style={[
              styles.logLine,
              l.kind === 'final' && styles.logFinal,
              l.kind === 'error' && styles.logError,
              l.kind === 'partial' && styles.logPartial,
            ]}>
            [{l.time}] {l.kind}: {l.text}
          </Text>
        ))}
      </View>
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  scroll: {flexGrow: 1, backgroundColor: '#F4F6F9'},
  container: {padding: 20, paddingBottom: 48},
  headerRow: {flexDirection: 'row', alignItems: 'center', gap: 12, marginBottom: 16},
  title: {fontSize: 22, fontWeight: '700', color: '#111'},
  card: {backgroundColor: '#FFF', borderRadius: 12, padding: 14, gap: 10, marginBottom: 14, elevation: 1},
  input: {
    borderWidth: 1,
    borderColor: '#D8DCE3',
    borderRadius: 8,
    paddingHorizontal: 10,
    paddingVertical: 8,
    fontSize: 14,
    color: '#222',
  },
  hint: {fontSize: 12, color: '#889', lineHeight: 18},
  logLine: {fontSize: 13, color: '#445', lineHeight: 19},
  logPartial: {color: '#1A73E8'},
  logFinal: {color: '#0B7A3B', fontWeight: '600'},
  logError: {color: '#C0392B'},
});
