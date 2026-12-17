import React, { useState } from "react";
import {
  Alert,
  Modal,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View,
} from "react-native";
import { changeOwnPassword, getStoredAccessToken } from "../api/starApi";

interface Props {
  visible: boolean;
  accessToken: string;
  accentColor?: string;
  onClose: () => void;
}

/**
 * Reusable Change Password modal for all STAR PLATFORM Mobile roles
 * (Teacher, Student, Parent) backed by POST /api/v1/auth/change-password.
 */
export function ChangePasswordModal({
  visible,
  accessToken,
  accentColor = "#0d47a1",
  onClose,
}: Props) {
  const [currentPassword, setCurrentPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [confirmPassword, setConfirmPassword] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const resetAndClose = () => {
    setCurrentPassword("");
    setNewPassword("");
    setConfirmPassword("");
    setError(null);
    onClose();
  };

  const handleSubmit = async () => {
    setError(null);
    if (!currentPassword) {
      setError("Please enter your current password.");
      return;
    }
    if (newPassword.length < 8) {
      setError("New password must be at least 8 characters long.");
      return;
    }
    if (newPassword !== confirmPassword) {
      setError("New passwords do not match.");
      return;
    }
    if (newPassword === currentPassword) {
      setError("New password must be different from your current password.");
      return;
    }

    setSubmitting(true);
    try {
      const token = (await getStoredAccessToken()) || accessToken;
      await changeOwnPassword(token, currentPassword, newPassword);
      resetAndClose();
      Alert.alert(
        "Password Updated",
        "Your password has been updated successfully. Your new password is active immediately."
      );
    } catch (err: unknown) {
      setError(
        err instanceof Error ? err.message : "Failed to update password."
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
            <Text style={styles.headerTitle}>Change Password</Text>
            <TouchableOpacity onPress={resetAndClose}>
              <Text style={styles.closeText}>Close</Text>
            </TouchableOpacity>
          </View>

          <View style={styles.body}>
            <Text style={styles.hintText}>
              Set a strong personal password (at least 8 characters).
            </Text>

            {error ? <Text style={styles.errorText}>{error}</Text> : null}

            <Text style={styles.label}>Current Password</Text>
            <TextInput
              style={styles.input}
              secureTextEntry
              value={currentPassword}
              onChangeText={setCurrentPassword}
              placeholder="Enter current password"
              autoCapitalize="none"
            />

            <Text style={styles.label}>New Password</Text>
            <TextInput
              style={styles.input}
              secureTextEntry
              value={newPassword}
              onChangeText={setNewPassword}
              placeholder="Minimum 8 characters"
              autoCapitalize="none"
            />

            <Text style={styles.label}>Confirm New Password</Text>
            <TextInput
              style={styles.input}
              secureTextEntry
              value={confirmPassword}
              onChangeText={setConfirmPassword}
              placeholder="Re-enter new password"
              autoCapitalize="none"
            />

            <TouchableOpacity
              style={[
                styles.submitBtn,
                { backgroundColor: accentColor },
                submitting && { opacity: 0.65 },
              ]}
              disabled={submitting}
              onPress={handleSubmit}
            >
              <Text style={styles.submitText}>
                {submitting ? "Updating Password..." : "Update Password"}
              </Text>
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
    backgroundColor: "rgba(4, 29, 77, 0.58)",
    justifyContent: "center",
    alignItems: "center",
    padding: 18,
  },
  card: {
    width: "100%",
    maxWidth: 420,
    backgroundColor: "#ffffff",
    borderRadius: 16,
    overflow: "hidden",
  },
  header: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
    paddingHorizontal: 16,
    paddingVertical: 14,
  },
  headerTitle: {
    color: "#ffffff",
    fontSize: 16,
    fontWeight: "800",
  },
  closeText: {
    color: "#ffffff",
    fontSize: 13,
    fontWeight: "700",
  },
  body: {
    padding: 16,
  },
  hintText: {
    fontSize: 12.5,
    color: "#526b8c",
    marginBottom: 8,
  },
  errorText: {
    fontSize: 12.5,
    color: "#d32f2f",
    fontWeight: "700",
    marginBottom: 6,
  },
  label: {
    fontSize: 12,
    fontWeight: "700",
    color: "#0b2447",
    marginTop: 8,
    marginBottom: 4,
  },
  input: {
    borderWidth: 1,
    borderColor: "#c8d8f0",
    borderRadius: 10,
    paddingHorizontal: 12,
    paddingVertical: 9,
    fontSize: 14,
    backgroundColor: "#f8fbff",
    color: "#0b2447",
  },
  submitBtn: {
    marginTop: 16,
    borderRadius: 12,
    paddingVertical: 13,
    alignItems: "center",
  },
  submitText: {
    color: "#ffffff",
    fontSize: 14.5,
    fontWeight: "800",
  },
});
