import React, { useEffect, useState } from "react";
import {
  ActivityIndicator,
  Alert,
  BackHandler,
  SafeAreaView,
  StatusBar,
  StyleSheet,
  Text,
  TouchableOpacity,
  View,
} from "react-native";
import {
  AuthResponseData,
  loadSavedSession,
  mobileLogout,
  resolveMobileRole,
} from "./src/api/starApi";
import { LoginScreen } from "./src/screens/LoginScreen";
import { ParentPortalScreen } from "./src/screens/ParentPortalScreen";
import { StudentPortalScreen } from "./src/screens/StudentPortalScreen";
import { TeacherPortalScreen } from "./src/screens/TeacherPortalScreen";
import { OfflineSyncBanner } from "./src/components/OfflineSyncBanner";
import { StarAiModal } from "./src/components/StarAiModal";
import { FeedbackModal } from "./src/components/FeedbackModal";

/**
 * Root entry point for STAR PLATFORM React Native Mobile App.
 * Restores SecureStore session on launch and performs strict state-based role routing:
 * - TEACHER -> TeacherPortalScreen (/api/v1/portal/teacher/me)
 * - STUDENT -> StudentPortalScreen (/api/v1/portal/student/me)
 * - Admin roles -> Clean notice guiding to STAR PLATFORM Web / Desktop with Sign Out
 */
export default function App() {
  const [session, setSession] = useState<AuthResponseData | null>(null);
  const [restoring, setRestoring] = useState(true);
  const [isOffline, setIsOffline] = useState(false);
  const [aiOpen, setAiOpen] = useState(false);
  const [feedbackOpen, setFeedbackOpen] = useState(false);

  useEffect(() => {
    let active = true;
    loadSavedSession()
      .then((saved) => {
        if (active && saved) {
          setSession(saved);
        }
      })
      .finally(() => {
        if (active) {
          setRestoring(false);
        }
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    // When logged out (session === null), prevent Android hardware Back from restoring prior screens
    if (session) return;
    const sub = BackHandler.addEventListener("hardwareBackPress", () => true);
    return () => sub.remove();
  }, [session]);

  const handleLogout = () => {
    Alert.alert(
      "Confirm Logout",
      "Are you sure you want to sign out of STAR PLATFORM?",
      [
        { text: "Cancel", style: "cancel" },
        {
          text: "Logout",
          style: "destructive",
          onPress: async () => {
            const token = session?.accessToken;
            setSession(null);
            await mobileLogout(token);
          },
        },
      ]
    );
  };

  if (restoring) {
    return (
      <SafeAreaView style={styles.splashContainer}>
        <StatusBar barStyle="light-content" backgroundColor="#041d4d" />
        <ActivityIndicator size="large" color="#ffffff" />
        <Text style={styles.splashTitle}>STAR PLATFORM</Text>
        <Text style={styles.splashSub}>Restoring secure session...</Text>
      </SafeAreaView>
    );
  }

  if (!session) {
    return (
      <>
        <StatusBar barStyle="light-content" backgroundColor="#041d4d" />
        <LoginScreen onAuthenticated={setSession} />
      </>
    );
  }

  const role = resolveMobileRole(session.user);

  const portalBody =
    role === "TEACHER" ? (
      <TeacherPortalScreen session={session} onLogout={handleLogout} />
    ) : role === "STUDENT" ? (
      <StudentPortalScreen session={session} onLogout={handleLogout} />
    ) : role === "PARENT" ? (
      <ParentPortalScreen session={session} onLogout={handleLogout} />
    ) : null;

  if (portalBody) {
    return (
      <View style={{ flex: 1 }}>
        <StatusBar barStyle="light-content" backgroundColor="#041d4d" />
        <OfflineSyncBanner onConnectivityChange={setIsOffline} />
        <View style={{ flex: 1 }}>{portalBody}</View>
        <TouchableOpacity
          style={styles.aiFab}
          onPress={() => setAiOpen(true)}
          accessibilityLabel="Ask STAR AI"
        >
          <Text style={styles.fabText}>✨ AI</Text>
        </TouchableOpacity>
        <TouchableOpacity
          style={styles.fbFab}
          onPress={() => setFeedbackOpen(true)}
          accessibilityLabel="Send Feedback"
        >
          <Text style={styles.fabText}>💬 Feedback</Text>
        </TouchableOpacity>
        <StarAiModal
          visible={aiOpen}
          accessToken={session.accessToken}
          roleLabel={role}
          isOffline={isOffline}
          onClose={() => setAiOpen(false)}
        />
        <FeedbackModal
          visible={feedbackOpen}
          accessToken={session.accessToken}
          screenName={`MOBILE_${role}_PORTAL`}
          onClose={() => setFeedbackOpen(false)}
        />
      </View>
    );
  }

  const fullName = `${session.user.firstName} ${session.user.lastName}`.trim();
  const roleLabel = session.user.superAdmin
    ? "Super Administrator"
    : (session.user.roles || []).join(", ") || "Administrator";

  return (
    <SafeAreaView style={styles.noticeContainer}>
      <StatusBar barStyle="light-content" backgroundColor="#041d4d" />
      <View style={styles.noticeCard}>
        <View style={styles.noticeBadge}>
          <Text style={styles.noticeBadgeText}>{roleLabel}</Text>
        </View>
        <Text style={styles.noticeTitle}>Admin Portal Uses Web or Desktop</Text>
        <Text style={styles.noticeBody}>
          Signed in as {fullName}. The STAR PLATFORM mobile app is dedicated to
          Teacher and Student self-service portals. Please use the STAR PLATFORM
          Web App or JavaFX Desktop App for Super Admin, School Admin, and
          Accountant administration.
        </Text>
        <TouchableOpacity style={styles.signOutBtn} onPress={handleLogout}>
          <Text style={styles.signOutBtnText}>Sign Out</Text>
        </TouchableOpacity>
      </View>
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  splashContainer: {
    flex: 1,
    backgroundColor: "#041d4d",
    alignItems: "center",
    justifyContent: "center",
    padding: 24,
    gap: 10,
  },
  splashTitle: {
    color: "#ffffff",
    fontSize: 22,
    fontWeight: "900",
    marginTop: 6,
  },
  splashSub: {
    color: "rgba(255,255,255,0.8)",
    fontSize: 13,
  },
  noticeContainer: {
    flex: 1,
    backgroundColor: "#041d4d",
    justifyContent: "center",
    padding: 22,
  },
  noticeCard: {
    backgroundColor: "#ffffff",
    borderRadius: 20,
    padding: 24,
    alignItems: "center",
  },
  noticeBadge: {
    backgroundColor: "#e6f0ff",
    borderRadius: 999,
    paddingHorizontal: 14,
    paddingVertical: 6,
    marginBottom: 14,
  },
  noticeBadgeText: {
    color: "#0d47a1",
    fontSize: 12,
    fontWeight: "800",
    textTransform: "uppercase",
  },
  noticeTitle: {
    fontSize: 20,
    fontWeight: "900",
    color: "#041d4d",
    textAlign: "center",
    marginBottom: 10,
  },
  noticeBody: {
    fontSize: 14,
    color: "#435c7a",
    textAlign: "center",
    lineHeight: 20,
    marginBottom: 22,
  },
  signOutBtn: {
    backgroundColor: "#d32f2f",
    borderRadius: 999,
    paddingVertical: 13,
    paddingHorizontal: 32,
    width: "100%",
    alignItems: "center",
  },
  signOutBtnText: {
    color: "#ffffff",
    fontWeight: "800",
    fontSize: 15,
  },
  aiFab: {
    position: "absolute",
    right: 16,
    bottom: 66,
    backgroundColor: "#d32f2f",
    borderRadius: 999,
    paddingHorizontal: 14,
    paddingVertical: 10,
    elevation: 6,
    shadowColor: "#000",
    shadowOpacity: 0.25,
    shadowRadius: 6,
    shadowOffset: { width: 0, height: 3 },
  },
  fbFab: {
    position: "absolute",
    right: 16,
    bottom: 18,
    backgroundColor: "#0d47a1",
    borderRadius: 999,
    paddingHorizontal: 14,
    paddingVertical: 10,
    elevation: 6,
    shadowColor: "#000",
    shadowOpacity: 0.25,
    shadowRadius: 6,
    shadowOffset: { width: 0, height: 3 },
  },
  fabText: {
    color: "#ffffff",
    fontSize: 12.5,
    fontWeight: "800",
  },
});
