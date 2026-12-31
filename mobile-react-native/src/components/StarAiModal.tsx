import React, { useState } from "react";
import {
  ActivityIndicator,
  Modal,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View,
} from "react-native";
import { AiChatMessage, askStarAi, getStoredAccessToken } from "../api/starApi";

interface Props {
  visible: boolean;
  accessToken: string;
  roleLabel: string;
  accentColor?: string;
  isOffline?: boolean;
  starters?: string[];
  onClose: () => void;
}

const DEFAULT_STARTERS = [
  "How do I check my latest results?",
  "Where can I download my report card PDF?",
  "How do I send feedback to Super Admin?",
];

/**
 * Interactive "Ask STAR AI" chat modal backed by POST /api/v1/ai/chat.
 * Gemini API key stays strictly on the backend server.
 */
export function StarAiModal({
  visible,
  accessToken,
  roleLabel,
  accentColor = "#041d4d",
  isOffline = false,
  starters = DEFAULT_STARTERS,
  onClose,
}: Props) {
  const [messages, setMessages] = useState<AiChatMessage[]>([]);
  const [input, setInput] = useState("");
  const [sending, setSending] = useState(false);

  const sendMessage = async (text: string) => {
    const prompt = text.trim();
    if (!prompt || sending) return;

    if (isOffline) {
      setMessages((prev) => [
        ...prev,
        { role: "user", content: prompt },
        {
          role: "assistant",
          content: "You are offline. Reconnect to the internet to ask STAR AI.",
        },
      ]);
      setInput("");
      return;
    }

    const prior = messages.slice(-12);
    setMessages((prev) => [...prev, { role: "user", content: prompt }]);
    setInput("");
    setSending(true);
    try {
      const token = (await getStoredAccessToken()) || accessToken;
      const res = await askStarAi(token, prompt, prior);
      setMessages((prev) => [...prev, { role: "assistant", content: res.reply }]);
    } catch (err: unknown) {
      setMessages((prev) => [
        ...prev,
        {
          role: "assistant",
          content:
            err instanceof Error
              ? err.message
              : "STAR AI is temporarily unavailable.",
        },
      ]);
    } finally {
      setSending(false);
    }
  };

  return (
    <Modal visible={visible} transparent animationType="slide" onRequestClose={onClose}>
      <View style={styles.backdrop}>
        <View style={styles.sheet}>
          <View style={[styles.header, { backgroundColor: accentColor }]}>
            <View>
              <Text style={styles.headerTitle}>Ask STAR AI</Text>
              <Text style={styles.headerSub}>Gemini Assistant • {roleLabel}</Text>
            </View>
            <View style={{ flexDirection: "row", alignItems: "center", gap: 12 }}>
              <TouchableOpacity onPress={() => setMessages([])}>
                <Text style={styles.clearText}>Clear</Text>
              </TouchableOpacity>
              <TouchableOpacity onPress={onClose} hitSlop={10}>
                <Text style={styles.closeBtn}>✕</Text>
              </TouchableOpacity>
            </View>
          </View>

          {isOffline ? (
            <View style={styles.offlineBanner}>
              <Text style={styles.offlineText}>
                You are offline. STAR AI requires an active internet connection.
              </Text>
            </View>
          ) : null}

          <ScrollView style={styles.messages} contentContainerStyle={{ padding: 14, gap: 10 }}>
            {messages.length === 0 ? (
              <View style={styles.emptyBox}>
                <Text style={styles.emptyTitle}>Hi! I'm STAR AI.</Text>
                <Text style={styles.emptySub}>
                  Ask me about STAR PLATFORM features, school workflows, or tap a starter prompt below.
                </Text>
              </View>
            ) : (
              messages.map((m, idx) => (
                <View
                  key={`${idx}-${m.role}`}
                  style={[
                    styles.bubble,
                    m.role === "user"
                      ? [styles.userBubble, { backgroundColor: "#0d47a1" }]
                      : styles.aiBubble,
                  ]}
                >
                  <Text
                    style={[
                      styles.bubbleText,
                      m.role === "user" ? { color: "#ffffff" } : { color: "#0f172a" },
                    ]}
                  >
                    {m.content}
                  </Text>
                </View>
              ))
            )}
            {sending ? (
              <View style={[styles.bubble, styles.aiBubble]}>
                <ActivityIndicator size="small" color="#0d47a1" />
              </View>
            ) : null}
          </ScrollView>

          <ScrollView
            horizontal
            showsHorizontalScrollIndicator={false}
            style={styles.startersRow}
            contentContainerStyle={{ gap: 8, paddingHorizontal: 12 }}
          >
            {starters.map((s) => (
              <TouchableOpacity
                key={s}
                style={styles.starterChip}
                onPress={() => sendMessage(s)}
                disabled={sending}
              >
                <Text style={styles.starterText}>{s}</Text>
              </TouchableOpacity>
            ))}
          </ScrollView>

          <View style={styles.inputRow}>
            <TextInput
              style={styles.input}
              placeholder="Ask STAR AI..."
              value={input}
              onChangeText={setInput}
              maxLength={2000}
              onSubmitEditing={() => sendMessage(input)}
            />
            <TouchableOpacity
              style={[styles.sendBtn, { backgroundColor: "#d32f2f", opacity: sending ? 0.65 : 1 }]}
              onPress={() => sendMessage(input)}
              disabled={sending}
            >
              <Text style={styles.sendText}>Send</Text>
            </TouchableOpacity>
          </View>
        </View>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  backdrop: {
    flex: 1,
    backgroundColor: "rgba(4,29,77,0.55)",
    justifyContent: "flex-end",
  },
  sheet: {
    backgroundColor: "#ffffff",
    borderTopLeftRadius: 20,
    borderTopRightRadius: 20,
    height: "82%",
    overflow: "hidden",
  },
  header: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingHorizontal: 16,
    paddingVertical: 14,
  },
  headerTitle: { color: "#ffffff", fontSize: 16, fontWeight: "900" },
  headerSub: { color: "rgba(255,255,255,0.8)", fontSize: 11.5 },
  clearText: { color: "#ffffff", fontSize: 12, fontWeight: "700" },
  closeBtn: { color: "#ffffff", fontSize: 18, fontWeight: "800" },
  offlineBanner: {
    backgroundColor: "#fef3c7",
    paddingHorizontal: 14,
    paddingVertical: 8,
    borderBottomWidth: 1,
    borderBottomColor: "#fcd34d",
  },
  offlineText: { color: "#92400e", fontSize: 12, fontWeight: "700" },
  messages: { flex: 1, backgroundColor: "#f8fafc" },
  emptyBox: { padding: 20, alignItems: "center" },
  emptyTitle: { fontSize: 16, fontWeight: "800", color: "#041d4d", marginBottom: 6 },
  emptySub: { fontSize: 13, color: "#64748b", textAlign: "center" },
  bubble: { maxWidth: "86%", borderRadius: 12, paddingHorizontal: 12, paddingVertical: 9 },
  userBubble: { alignSelf: "flex-end", borderBottomRightRadius: 4 },
  aiBubble: {
    alignSelf: "flex-start",
    backgroundColor: "#ffffff",
    borderWidth: 1,
    borderColor: "#e2e8f0",
    borderBottomLeftRadius: 4,
  },
  bubbleText: { fontSize: 13.5, lineHeight: 19 },
  startersRow: {
    maxHeight: 46,
    borderTopWidth: 1,
    borderTopColor: "#e2e8f0",
    backgroundColor: "#ffffff",
    paddingVertical: 8,
  },
  starterChip: {
    backgroundColor: "#eff6ff",
    borderColor: "#bfdbfe",
    borderWidth: 1,
    borderRadius: 999,
    paddingHorizontal: 12,
    paddingVertical: 5,
    justifyContent: "center",
  },
  starterText: { color: "#0d47a1", fontSize: 12, fontWeight: "700" },
  inputRow: {
    flexDirection: "row",
    alignItems: "center",
    gap: 8,
    padding: 12,
    borderTopWidth: 1,
    borderTopColor: "#e2e8f0",
    backgroundColor: "#ffffff",
  },
  input: {
    flex: 1,
    borderWidth: 1,
    borderColor: "#cbd5e1",
    borderRadius: 999,
    paddingHorizontal: 14,
    paddingVertical: 9,
    fontSize: 14,
    backgroundColor: "#f8fafc",
  },
  sendBtn: {
    borderRadius: 999,
    paddingHorizontal: 18,
    paddingVertical: 10,
  },
  sendText: { color: "#ffffff", fontWeight: "800", fontSize: 13.5 },
});
