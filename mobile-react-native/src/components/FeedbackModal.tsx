import React, { useEffect, useState } from "react";
import {
  ActivityIndicator,
  Alert,
  Modal,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View,
} from "react-native";
import {
  FeedbackCategory,
  FeedbackDto,
  getStoredAccessToken,
  listMyFeedback,
  submitFeedback,
} from "../api/starApi";

interface Props {
  visible: boolean;
  accessToken: string;
  accentColor?: string;
  screenName?: string;
  onClose: () => void;
}

const CATEGORIES: { value: FeedbackCategory; label: string }[] = [
  { value: "SUGGESTION", label: "Suggestion" },
  { value: "FEATURE_REQUEST", label: "Feature" },
  { value: "BUG", label: "Bug" },
  { value: "COMPLAINT", label: "Complaint" },
  { value: "PRAISE", label: "Praise" },
  { value: "OTHER", label: "Other" },
];

/**
 * Reusable Feedback modal for all STAR PLATFORM Mobile roles
 * (Teacher, Student, Parent). Sends private feedback directly to the
 * Super Admin via POST /api/v1/feedback and displays replies from
 * GET /api/v1/feedback/mine.
 */
export function FeedbackModal({
  visible,
  accessToken,
  accentColor = "#0d47a1",
  screenName,
  onClose,
}: Props) {
  const [tab, setTab] = useState<"SEND" | "MINE">("SEND");
  const [category, setCategory] = useState<FeedbackCategory>("SUGGESTION");
  const [rating, setRating] = useState<number>(5);
  const [subject, setSubject] = useState("");
  const [message, setMessage] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [items, setItems] = useState<FeedbackDto[]>([]);
  const [loadingMine, setLoadingMine] = useState(false);

  const loadMine = async () => {
    setLoadingMine(true);
    try {
      const token = (await getStoredAccessToken()) || accessToken;
      const data = await listMyFeedback(token);
      setItems(Array.isArray(data) ? data : []);
    } catch {
      // Keep UI calm; user can retry by toggling tab
    } finally {
      setLoadingMine(false);
    }
  };

  useEffect(() => {
    if (visible) {
      loadMine();
    }
  }, [visible]);

  const resetAndClose = () => {
    setError(null);
    onClose();
  };

  const handleSubmit = async () => {
    setError(null);
    const trimmedSubject = subject.trim();
    const trimmedMessage = message.trim();
    if (!trimmedSubject) {
      setError("Please enter a short subject.");
      return;
    }
    if (!trimmedMessage) {
      setError("Please enter your feedback message.");
      return;
    }

    setSubmitting(true);
    try {
      const token = (await getStoredAccessToken()) || accessToken;
      const created = await submitFeedback(token, {
        category,
        rating: rating > 0 ? rating : null,
        subject: trimmedSubject,
        message: trimmedMessage,
        pageUrlOrScreen: screenName,
      });
      setSubject("");
      setMessage("");
      setRating(5);
      setCategory("SUGGESTION");
      Alert.alert(
        "Feedback Sent!",
        `Thank you! Your feedback (${created.referenceNumber}) was sent privately to the Super Admin.`
      );
      await loadMine();
      setTab("MINE");
    } catch (err: unknown) {
      setError(
        err instanceof Error ? err.message : "Could not send feedback."
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      visible={visible}
      transparent
      animationType="fade"
      onRequestClose={resetAndClose}
    >
      <View style={styles.backdrop}>
        <View style={styles.card}>
          <View style={[styles.header, { backgroundColor: accentColor }]}>
            <Text style={styles.headerTitle}>Feedback to Super Admin</Text>
            <TouchableOpacity onPress={resetAndClose} hitSlop={10}>
              <Text style={styles.closeBtn}>✕</Text>
            </TouchableOpacity>
          </View>

          <View style={styles.tabsRow}>
            <TouchableOpacity
              style={[
                styles.tabBtn,
                tab === "SEND" && { borderBottomColor: accentColor, borderBottomWidth: 2 },
              ]}
              onPress={() => setTab("SEND")}
            >
              <Text style={[styles.tabText, tab === "SEND" && { color: accentColor }]}>
                Send Feedback
              </Text>
            </TouchableOpacity>
            <TouchableOpacity
              style={[
                styles.tabBtn,
                tab === "MINE" && { borderBottomColor: accentColor, borderBottomWidth: 2 },
              ]}
              onPress={() => {
                setTab("MINE");
                loadMine();
              }}
            >
              <Text style={[styles.tabText, tab === "MINE" && { color: accentColor }]}>
                My Replies ({items.length})
              </Text>
            </TouchableOpacity>
          </View>

          <ScrollView style={styles.body} contentContainerStyle={{ paddingBottom: 16 }}>
            {tab === "SEND" ? (
              <>
                <Text style={styles.hint}>
                  Private message sent directly to the STAR PLATFORM Super Admin.
                </Text>

                {error ? (
                  <View style={styles.errorBox}>
                    <Text style={styles.errorText}>{error}</Text>
                  </View>
                ) : null}

                <Text style={styles.label}>Category</Text>
                <View style={styles.chipWrap}>
                  {CATEGORIES.map((c) => {
                    const active = category === c.value;
                    return (
                      <TouchableOpacity
                        key={c.value}
                        style={[
                          styles.chip,
                          active && { backgroundColor: accentColor, borderColor: accentColor },
                        ]}
                        onPress={() => setCategory(c.value)}
                      >
                        <Text style={[styles.chipText, active && { color: "#ffffff" }]}>
                          {c.label}
                        </Text>
                      </TouchableOpacity>
                    );
                  })}
                </View>

                <Text style={styles.label}>Rating (Optional)</Text>
                <View style={styles.starsRow}>
                  {[1, 2, 3, 4, 5].map((star) => (
                    <TouchableOpacity
                      key={star}
                      onPress={() => setRating(rating === star ? 0 : star)}
                      hitSlop={6}
                    >
                      <Text
                        style={[
                          styles.star,
                          { color: star <= rating ? "#f59e0b" : "#cbd5e1" },
                        ]}
                      >
                        ★
                      </Text>
                    </TouchableOpacity>
                  ))}
                  <Text style={styles.starMeta}>
                    {rating > 0 ? `${rating}/5` : "Not rated"}
                  </Text>
                </View>

                <Text style={styles.label}>Subject</Text>
                <TextInput
                  style={styles.input}
                  placeholder="Short summary..."
                  maxLength={200}
                  value={subject}
                  onChangeText={setSubject}
                />

                <Text style={styles.label}>Message</Text>
                <TextInput
                  style={[styles.input, styles.textArea]}
                  placeholder="Share suggestions, bugs, or feature ideas..."
                  maxLength={4000}
                  multiline
                  textAlignVertical="top"
                  value={message}
                  onChangeText={setMessage}
                />

                <TouchableOpacity
                  style={[
                    styles.submitBtn,
                    { backgroundColor: accentColor, opacity: submitting ? 0.7 : 1 },
                  ]}
                  onPress={handleSubmit}
                  disabled={submitting}
                >
                  <Text style={styles.submitBtnText}>
                    {submitting ? "Sending..." : "Send to Super Admin"}
                  </Text>
                </TouchableOpacity>
              </>
            ) : loadingMine ? (
              <View style={{ padding: 24, alignItems: "center" }}>
                <ActivityIndicator color={accentColor} />
                <Text style={styles.hint}>Loading your feedback...</Text>
              </View>
            ) : items.length === 0 ? (
              <Text style={styles.emptyText}>
                You have not sent any feedback yet.
              </Text>
            ) : (
              items.map((item) => (
                <View key={item.id} style={styles.historyCard}>
                  <View style={styles.historyTop}>
                    <Text style={styles.historyRef}>{item.referenceNumber}</Text>
                    <Text style={styles.historyStatus}>{item.status}</Text>
                  </View>
                  <Text style={styles.historySubject}>{item.subject}</Text>
                  <Text style={styles.historyMsg}>{item.message}</Text>
                  {item.superAdminReply ? (
                    <View style={styles.replyBox}>
                      <Text style={styles.replyTitle}>Super Admin Reply</Text>
                      <Text style={styles.replyText}>{item.superAdminReply}</Text>
                    </View>
                  ) : (
                    <Text style={styles.awaitingText}>Awaiting review...</Text>
                  )}
                </View>
              ))
            )}
          </ScrollView>
        </View>
      </View>
    </Modal>
  );
}

const styles = StyleSheet.create({
  backdrop: {
    flex: 1,
    backgroundColor: "rgba(4,29,77,0.65)",
    justifyContent: "center",
    padding: 18,
  },
  card: {
    backgroundColor: "#ffffff",
    borderRadius: 16,
    overflow: "hidden",
    maxHeight: "88%",
  },
  header: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingHorizontal: 16,
    paddingVertical: 14,
  },
  headerTitle: {
    color: "#ffffff",
    fontSize: 16,
    fontWeight: "800",
  },
  closeBtn: {
    color: "#ffffff",
    fontSize: 18,
    fontWeight: "800",
  },
  tabsRow: {
    flexDirection: "row",
    borderBottomWidth: 1,
    borderBottomColor: "#e2e8f0",
  },
  tabBtn: {
    flex: 1,
    paddingVertical: 11,
    alignItems: "center",
  },
  tabText: {
    fontSize: 13,
    fontWeight: "700",
    color: "#64748b",
  },
  body: {
    padding: 16,
  },
  hint: {
    fontSize: 12,
    color: "#475569",
    marginBottom: 10,
  },
  errorBox: {
    backgroundColor: "#fee2e2",
    borderRadius: 8,
    padding: 10,
    marginBottom: 10,
  },
  errorText: {
    color: "#b91c1c",
    fontSize: 12,
    fontWeight: "700",
  },
  label: {
    fontSize: 12,
    fontWeight: "700",
    color: "#041d4d",
    marginTop: 8,
    marginBottom: 5,
  },
  chipWrap: {
    flexDirection: "row",
    flexWrap: "wrap",
    gap: 6,
  },
  chip: {
    borderWidth: 1,
    borderColor: "#cbd5e1",
    borderRadius: 999,
    paddingHorizontal: 11,
    paddingVertical: 5,
    backgroundColor: "#f8fafc",
  },
  chipText: {
    fontSize: 12,
    fontWeight: "700",
    color: "#334155",
  },
  starsRow: {
    flexDirection: "row",
    alignItems: "center",
    gap: 6,
  },
  star: {
    fontSize: 26,
  },
  starMeta: {
    fontSize: 12,
    color: "#64748b",
    marginLeft: 6,
  },
  input: {
    borderWidth: 1,
    borderColor: "#cbd5e1",
    borderRadius: 10,
    paddingHorizontal: 12,
    paddingVertical: 9,
    fontSize: 14,
    color: "#0f172a",
    backgroundColor: "#f8fafc",
  },
  textArea: {
    minHeight: 96,
  },
  submitBtn: {
    marginTop: 14,
    borderRadius: 10,
    paddingVertical: 12,
    alignItems: "center",
  },
  submitBtnText: {
    color: "#ffffff",
    fontWeight: "800",
    fontSize: 14,
  },
  emptyText: {
    textAlign: "center",
    color: "#64748b",
    fontSize: 13,
    paddingVertical: 26,
  },
  historyCard: {
    borderWidth: 1,
    borderColor: "#e2e8f0",
    borderRadius: 10,
    padding: 12,
    marginBottom: 10,
    backgroundColor: "#f8fafc",
  },
  historyTop: {
    flexDirection: "row",
    justifyContent: "space-between",
    marginBottom: 4,
  },
  historyRef: {
    fontSize: 11,
    fontWeight: "800",
    color: "#0d47a1",
  },
  historyStatus: {
    fontSize: 11,
    fontWeight: "800",
    color: "#475569",
  },
  historySubject: {
    fontSize: 14,
    fontWeight: "800",
    color: "#0f172a",
    marginBottom: 4,
  },
  historyMsg: {
    fontSize: 13,
    color: "#334155",
    marginBottom: 8,
  },
  replyBox: {
    backgroundColor: "#eff6ff",
    borderLeftWidth: 3,
    borderLeftColor: "#0d47a1",
    padding: 8,
    borderRadius: 6,
  },
  replyTitle: {
    fontSize: 11,
    fontWeight: "800",
    color: "#0d47a1",
    marginBottom: 2,
  },
  replyText: {
    fontSize: 12,
    color: "#1e293b",
  },
  awaitingText: {
    fontSize: 11,
    fontStyle: "italic",
    color: "#64748b",
  },
});
