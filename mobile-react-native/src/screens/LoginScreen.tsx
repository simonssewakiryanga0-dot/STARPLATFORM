import React, { useState } from "react";
import { View, Text, TextInput, TouchableOpacity, StyleSheet, Alert, Platform } from "react-native";
import { mobileLogin, AuthResponseData } from "../api/starApi";

interface Props {
  onAuthenticated: (session: AuthResponseData) => void;
}

/**
 * Mobile Login Screen matching the approved STAR PLATFORM Login mockup.
 * Automatically detects the user's school from their registration code (e.g., VU-SF-1024).
 */
export function LoginScreen({ onAuthenticated }: Props) {
  const [role, setRole] = useState<"STUDENT" | "TEACHER" | "SCHOOL_ADMIN">("STUDENT");
  const [identifier, setIdentifier] = useState("");
  const [password, setPassword] = useState("");
  const [loading, setLoading] = useState(false);

  const handleLogin = async () => {
    if (!identifier.trim() || !password) {
      Alert.alert("Validation", "Please enter your Registration Number/Email and Password.");
      return;
    }
    setLoading(true);
    try {
      const clientType = Platform.OS === "ios" ? "IOS" : "ANDROID";
      const data = await mobileLogin(identifier.trim(), password, clientType);
      onAuthenticated(data);
    } catch (err: any) {
      Alert.alert("Login Failed", err?.message || "Check your credentials and connection.");
    } finally {
      setLoading(false);
    }
  };

  return (
    <View style={styles.container}>
      <View style={styles.card}>
        <Text style={styles.title}>Welcome Back</Text>
        <Text style={styles.subtitle}>Log in to your school</Text>

        <View style={styles.roleRow}>
          {(["STUDENT", "TEACHER", "SCHOOL_ADMIN"] as const).map((r) => (
            <TouchableOpacity
              key={r}
              style={[styles.pill, role === r && styles.pillActive]}
              onPress={() => setRole(r)}
            >
              <Text style={[styles.pillText, role === r && styles.pillTextActive]}>
                {r === "SCHOOL_ADMIN" ? "School Admin" : r === "TEACHER" ? "Teacher" : "Student"}
              </Text>
            </TouchableOpacity>
          ))}
        </View>

        <Text style={styles.label}>Registration Number / Username</Text>
        <TextInput
          style={styles.input}
          placeholder="VU-SF-1024 — Your code tells us your school"
          autoCapitalize="none"
          value={identifier}
          onChangeText={setIdentifier}
        />

        <Text style={styles.label}>Password</Text>
        <TextInput
          style={styles.input}
          placeholder="Enter your password"
          secureTextEntry
          value={password}
          onChangeText={setPassword}
        />

        <TouchableOpacity style={styles.loginBtn} onPress={handleLogin} disabled={loading}>
          <Text style={styles.loginBtnText}>{loading ? "Signing in..." : "Login"}</Text>
        </TouchableOpacity>
      </View>
      <Text style={styles.footer}>Star Platform • Learn • Manage • Excel</Text>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, backgroundColor: "#041d4d", justifyContent: "center", padding: 20 },
  card: { backgroundColor: "#ffffff", borderRadius: 20, padding: 24 },
  title: { fontSize: 24, fontWeight: "800", color: "#041d4d", textAlign: "center" },
  subtitle: { fontSize: 14, color: "#415a77", textAlign: "center", marginBottom: 18 },
  roleRow: { flexDirection: "row", justifyContent: "space-between", gap: 6, marginBottom: 18 },
  pill: { flex: 1, backgroundColor: "#e5ecf4", borderRadius: 999, paddingVertical: 8, alignItems: "center" },
  pillActive: { backgroundColor: "#0d47a1" },
  pillText: { fontSize: 12, fontWeight: "600", color: "#0f2544" },
  pillTextActive: { color: "#ffffff" },
  label: { fontSize: 13, fontWeight: "700", color: "#082d75", marginBottom: 6 },
  input: { borderWidth: 1.5, borderColor: "#d6e4f5", borderRadius: 10, padding: 12, marginBottom: 14 },
  loginBtn: { backgroundColor: "#0d47a1", borderRadius: 999, paddingVertical: 14, alignItems: "center", marginTop: 6 },
  loginBtnText: { color: "#ffffff", fontWeight: "800", fontSize: 16 },
  footer: { color: "rgba(255,255,255,0.8)", textAlign: "center", marginTop: 22, fontSize: 13 },
});
