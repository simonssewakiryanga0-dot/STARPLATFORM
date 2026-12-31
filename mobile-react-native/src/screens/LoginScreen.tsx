import React, { useState } from "react";
import {
  ActivityIndicator,
  Alert,
  Image,
  KeyboardAvoidingView,
  Platform,
  SafeAreaView,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View,
} from "react-native";
import {
  API_BASE_URL,
  AuthResponseData,
  InstitutionChoice,
  StarApiError,
  mobileLogin,
} from "../api/starApi";

const OFFICIAL_LOGO = require("../../assets/star-platform-logo.jpg");

interface Props {
  onAuthenticated: (session: AuthResponseData) => void;
}

type RoleHint = "STUDENT" | "TEACHER" | "PARENT";

/**
 * Mobile Login Screen preserving the unmodified official STAR PLATFORM logo
 * and Royal Blue (#041d4d / #0d47a1), Star Red (#d32f2f), and crisp white card palette.
 */
export function LoginScreen({ onAuthenticated }: Props) {
  const [roleHint, setRoleHint] = useState<RoleHint>("STUDENT");
  const [identifier, setIdentifier] = useState("");
  const [password, setPassword] = useState("");
  const [showPassword, setShowPassword] = useState(false);
  const [schoolChoices, setSchoolChoices] = useState<InstitutionChoice[]>([]);
  const [loading, setLoading] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const handleLogin = async (institutionCode?: string) => {
    const trimmedId = identifier.trim();
    if (!trimmedId || !password) {
      const msg = "Please enter your Email, Phone Number, or Student/Staff ID and Password.";
      setErrorMessage(msg);
      Alert.alert("Validation", msg);
      return;
    }

    setErrorMessage(null);
    setLoading(true);
    try {
      const clientType = Platform.OS === "ios" ? "IOS" : "ANDROID";
      const session = await mobileLogin(trimmedId, password, clientType, institutionCode);
      setSchoolChoices([]);
      onAuthenticated(session);
    } catch (err: unknown) {
      if (
        err instanceof StarApiError &&
        err.errorCode === "INSTITUTION_CODE_REQUIRED"
      ) {
        const payload = err.data as { institutions?: InstitutionChoice[] } | undefined;
        if (payload?.institutions && payload.institutions.length > 0) {
          setSchoolChoices(payload.institutions);
          setErrorMessage("Your account belongs to multiple schools. Tap your school below to continue.");
          return;
        }
      }
      const message =
        err instanceof Error
          ? err.message
          : "Unable to sign in. Check your credentials and network connection.";
      setErrorMessage(message);
      Alert.alert("Login Failed", message);
    } finally {
      setLoading(false);
    }
  };

  return (
    <SafeAreaView style={styles.safeArea}>
      <KeyboardAvoidingView
        style={styles.flex}
        behavior={Platform.OS === "ios" ? "padding" : undefined}
      >
        <ScrollView
          contentContainerStyle={styles.scrollContainer}
          keyboardShouldPersistTaps="handled"
        >
          <View style={styles.brandHeader}>
            <View style={styles.logoFrame}>
              <Image
                source={OFFICIAL_LOGO}
                style={styles.logoImage}
                resizeMode="contain"
                accessibilityLabel="STAR PLATFORM official logo"
              />
            </View>
            <Text style={styles.brandTitle}>
              STAR <Text style={styles.brandAccent}>PLATFORM</Text>
            </Text>
            <Text style={styles.brandSubtitle}>Learn • Manage • Excel</Text>
          </View>

          <View style={styles.card}>
            <Text style={styles.title}>Welcome Back</Text>
            <Text style={styles.subtitle}>
              Sign in to your Student, Teacher, or Parent mobile portal
            </Text>

            <View style={styles.roleRow}>
              {(["STUDENT", "TEACHER", "PARENT"] as const).map((hint) => {
                const active = roleHint === hint;
                return (
                  <TouchableOpacity
                    key={hint}
                    style={[styles.pill, active && styles.pillActive]}
                    onPress={() => {
                      setRoleHint(hint);
                      setErrorMessage(null);
                    }}
                    disabled={loading}
                  >
                    <Text style={[styles.pillText, active && styles.pillTextActive]}>
                      {hint === "STUDENT"
                        ? "Student"
                        : hint === "TEACHER"
                          ? "Teacher"
                          : "Parent"}
                    </Text>
                  </TouchableOpacity>
                );
              })}
            </View>

            <Text style={styles.label}>
              {roleHint === "STUDENT"
                ? "Admission No., Phone, or Email"
                : roleHint === "TEACHER"
                  ? "Staff ID, Phone, or Email"
                  : "Parent Email, Phone, or Username"}
            </Text>
            <TextInput
              style={styles.input}
              placeholder={
                roleHint === "STUDENT"
                  ? "e.g. KSA-2026-0004, +256700..., or email"
                  : roleHint === "TEACHER"
                    ? "e.g. KSA-TEA-001, +256700..., or email"
                    : "e.g. parent@school.ug or +256700..."
              }
              placeholderTextColor="#7b8fa8"
              autoCapitalize="none"
              autoCorrect={false}
              keyboardType="email-address"
              value={identifier}
              onChangeText={(txt) => {
                setIdentifier(txt);
                if (schoolChoices.length > 0) setSchoolChoices([]);
              }}
              editable={!loading}
              returnKeyType="next"
            />

            <Text style={styles.label}>Password</Text>
            <View style={styles.passwordRow}>
              <TextInput
                style={styles.passwordInput}
                placeholder="Enter your password"
                placeholderTextColor="#7b8fa8"
                secureTextEntry={!showPassword}
                value={password}
                onChangeText={setPassword}
                editable={!loading}
                returnKeyType="done"
                onSubmitEditing={() => handleLogin()}
              />
              <TouchableOpacity
                style={styles.togglePwdBtn}
                onPress={() => setShowPassword((prev) => !prev)}
                disabled={loading}
                accessibilityLabel={showPassword ? "Hide password" : "Show password"}
              >
                <Text style={styles.togglePwdText}>
                  {showPassword ? "Hide" : "Show"}
                </Text>
              </TouchableOpacity>
            </View>

            {schoolChoices.length > 0 ? (
              <View style={styles.schoolPickerBox}>
                <Text style={styles.schoolPickerTitle}>Select Your School</Text>
                {schoolChoices.map((school) => (
                  <TouchableOpacity
                    key={school.code}
                    style={styles.schoolChoiceBtn}
                    onPress={() => handleLogin(school.code)}
                    disabled={loading}
                  >
                    <Text style={styles.schoolChoiceName}>{school.name}</Text>
                    <Text style={styles.schoolChoiceCode}>{school.code}</Text>
                  </TouchableOpacity>
                ))}
              </View>
            ) : null}

            {errorMessage ? (
              <View style={styles.errorBox}>
                <Text style={styles.errorText}>{errorMessage}</Text>
              </View>
            ) : null}

            <TouchableOpacity
              style={[styles.loginBtn, loading && styles.loginBtnDisabled]}
              onPress={() => handleLogin()}
              disabled={loading}
            >
              {loading ? (
                <ActivityIndicator color="#ffffff" />
              ) : (
                <Text style={styles.loginBtnText}>Sign In to STAR PLATFORM</Text>
              )}
            </TouchableOpacity>

            <Text style={styles.helperText}>
              Your school is detected automatically from your portal account.
            </Text>
          </View>

          <Text style={styles.footer}>
            STAR PLATFORM Mobile • {API_BASE_URL}
          </Text>
        </ScrollView>
      </KeyboardAvoidingView>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safeArea: {
    flex: 1,
    backgroundColor: "#041d4d",
  },
  flex: {
    flex: 1,
  },
  scrollContainer: {
    flexGrow: 1,
    justifyContent: "center",
    paddingHorizontal: 20,
    paddingVertical: 28,
  },
  brandHeader: {
    alignItems: "center",
    marginBottom: 20,
  },
  logoFrame: {
    backgroundColor: "#ffffff",
    borderRadius: 18,
    padding: 8,
    marginBottom: 12,
    shadowColor: "#000000",
    shadowOpacity: 0.28,
    shadowRadius: 10,
    shadowOffset: { width: 0, height: 4 },
    elevation: 6,
  },
  logoImage: {
    width: 112,
    height: 112,
    borderRadius: 10,
  },
  brandTitle: {
    fontSize: 24,
    fontWeight: "900",
    color: "#ffffff",
    letterSpacing: 0.8,
  },
  brandAccent: {
    color: "#ff5252",
  },
  brandSubtitle: {
    color: "rgba(255,255,255,0.82)",
    fontSize: 13,
    fontWeight: "600",
    marginTop: 2,
  },
  card: {
    backgroundColor: "#ffffff",
    borderRadius: 20,
    padding: 22,
    shadowColor: "#000000",
    shadowOpacity: 0.25,
    shadowRadius: 14,
    shadowOffset: { width: 0, height: 6 },
    elevation: 6,
  },
  title: {
    fontSize: 22,
    fontWeight: "800",
    color: "#041d4d",
    textAlign: "center",
  },
  subtitle: {
    fontSize: 13,
    color: "#4a6382",
    textAlign: "center",
    marginTop: 4,
    marginBottom: 16,
  },
  roleRow: {
    flexDirection: "row",
    gap: 8,
    marginBottom: 18,
  },
  pill: {
    flex: 1,
    backgroundColor: "#e8eff9",
    borderRadius: 999,
    paddingVertical: 10,
    alignItems: "center",
    borderWidth: 1,
    borderColor: "#d0dff2",
  },
  pillActive: {
    backgroundColor: "#0d47a1",
    borderColor: "#0d47a1",
  },
  pillText: {
    fontSize: 13,
    fontWeight: "700",
    color: "#0b2e6b",
  },
  pillTextActive: {
    color: "#ffffff",
  },
  label: {
    fontSize: 13,
    fontWeight: "700",
    color: "#082d75",
    marginBottom: 6,
  },
  input: {
    borderWidth: 1.5,
    borderColor: "#cfdff2",
    backgroundColor: "#f8fbff",
    borderRadius: 12,
    paddingHorizontal: 14,
    paddingVertical: 12,
    fontSize: 14,
    color: "#041d4d",
    marginBottom: 14,
  },
  passwordRow: {
    flexDirection: "row",
    alignItems: "center",
    borderWidth: 1.5,
    borderColor: "#cfdff2",
    backgroundColor: "#f8fbff",
    borderRadius: 12,
    marginBottom: 14,
    paddingRight: 10,
  },
  passwordInput: {
    flex: 1,
    paddingHorizontal: 14,
    paddingVertical: 12,
    fontSize: 14,
    color: "#041d4d",
  },
  togglePwdBtn: {
    paddingHorizontal: 8,
    paddingVertical: 6,
  },
  togglePwdText: {
    color: "#0d47a1",
    fontSize: 12.5,
    fontWeight: "700",
  },
  schoolPickerBox: {
    backgroundColor: "#eef5ff",
    borderWidth: 1,
    borderColor: "#b8d0f5",
    borderRadius: 12,
    padding: 12,
    marginBottom: 12,
    gap: 8,
  },
  schoolPickerTitle: {
    fontSize: 12.5,
    fontWeight: "800",
    color: "#041d4d",
  },
  schoolChoiceBtn: {
    flexDirection: "row",
    justifyContent: "space-between",
    alignItems: "center",
    backgroundColor: "#ffffff",
    borderRadius: 10,
    borderWidth: 1,
    borderColor: "#d0dff2",
    paddingHorizontal: 12,
    paddingVertical: 10,
  },
  schoolChoiceName: {
    fontSize: 13.5,
    fontWeight: "700",
    color: "#041d4d",
    flex: 1,
  },
  schoolChoiceCode: {
    fontSize: 12,
    fontWeight: "800",
    color: "#0d47a1",
    marginLeft: 8,
  },
  errorBox: {
    backgroundColor: "#ffebee",
    borderColor: "#ef9a9a",
    borderWidth: 1,
    borderRadius: 10,
    padding: 10,
    marginBottom: 12,
  },
  errorText: {
    color: "#c62828",
    fontSize: 12.5,
    fontWeight: "600",
  },
  loginBtn: {
    backgroundColor: "#d32f2f",
    borderRadius: 999,
    paddingVertical: 14,
    alignItems: "center",
    marginTop: 4,
  },
  loginBtnDisabled: {
    opacity: 0.7,
  },
  loginBtnText: {
    color: "#ffffff",
    fontWeight: "800",
    fontSize: 15,
  },
  helperText: {
    fontSize: 11.5,
    color: "#5f7694",
    textAlign: "center",
    marginTop: 12,
  },
  footer: {
    color: "rgba(255,255,255,0.68)",
    textAlign: "center",
    marginTop: 20,
    fontSize: 11.5,
  },
});
