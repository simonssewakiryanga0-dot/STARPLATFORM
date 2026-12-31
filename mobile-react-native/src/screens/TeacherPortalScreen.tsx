import React, { useCallback, useEffect, useMemo, useState } from "react";
import {
  ActivityIndicator,
  Alert,
  RefreshControl,
  SafeAreaView,
  ScrollView,
  StyleSheet,
  Text,
  TextInput,
  TouchableOpacity,
  View,
} from "react-native";
import {
  AssessmentComponentDto,
  AttendanceSessionType,
  AttendanceStatus,
  AuthResponseData,
  TeacherAssignmentItemDto,
  TeacherPortalOverviewDto,
  TeacherRosterStudentDto,
  createTeacherAttendanceSession,
  enterTeacherMarks,
  fetchTeacherPortalOverview,
  submitTeacherAttendanceRecords,
} from "../api/starApi";
import { ChangePasswordModal } from "../components/ChangePasswordModal";
import { FeedbackModal } from "../components/FeedbackModal";

interface Props {
  session: AuthResponseData;
  onLogout: () => void;
}

type TeacherTab = "CLASSES" | "ATTENDANCE" | "MARKS";

const STATUS_CYCLE: AttendanceStatus[] = ["PRESENT", "ABSENT", "LATE", "EXCUSED"];
const SESSION_TYPES: AttendanceSessionType[] = [
  "SUBJECT",
  "CLASS",
  "PRACTICAL",
  "MORNING",
  "AFTERNOON",
];

function nextAttendanceStatus(current: AttendanceStatus): AttendanceStatus {
  const idx = STATUS_CYCLE.indexOf(current);
  return STATUS_CYCLE[(idx + 1) % STATUS_CYCLE.length];
}

function getTodayIsoDate(): string {
  const now = new Date();
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, "0");
  const d = String(now.getDate()).padStart(2, "0");
  return `${y}-${m}-${d}`;
}

function statusPillStyle(status: string): { bg: string; text: string } {
  switch (status.toUpperCase()) {
    case "PRESENT":
    case "ACTIVE":
    case "COMPLETED":
    case "PASS":
      return { bg: "#e6f4ea", text: "#1b873f" };
    case "ABSENT":
    case "FAIL":
      return { bg: "#ffebee", text: "#d32f2f" };
    case "LATE":
    case "OPEN":
      return { bg: "#fff4e5", text: "#c76c00" };
    default:
      return { bg: "#e6f0ff", text: "#0d47a1" };
  }
}

export function TeacherPortalScreen({ session, onLogout }: Props) {
  const [activeTab, setActiveTab] = useState<TeacherTab>("CLASSES");
  const [overview, setOverview] = useState<TeacherPortalOverviewDto | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showPwdModal, setShowPwdModal] = useState(false);
  const [showFeedbackModal, setShowFeedbackModal] = useState(false);

  // Attendance tab state
  const [selectedAttAssignmentId, setSelectedAttAssignmentId] = useState<string>("");
  const [sessionDate, setSessionDate] = useState<string>(getTodayIsoDate());
  const [sessionType, setSessionType] = useState<AttendanceSessionType>("SUBJECT");
  const [attendanceMap, setAttendanceMap] = useState<Record<string, AttendanceStatus>>({});
  const [savingAttendance, setSavingAttendance] = useState(false);

  // Marks tab state
  const [selectedMarksAssignmentId, setSelectedMarksAssignmentId] = useState<string>("");
  const [selectedComponentId, setSelectedComponentId] = useState<string>("");
  const [marksInputs, setMarksInputs] = useState<Record<string, string>>({});
  const [savingMarks, setSavingMarks] = useState(false);

  const loadOverview = useCallback(
    async (isRefresh = false) => {
      if (isRefresh) {
        setRefreshing(true);
      } else {
        setLoading(true);
      }
      setError(null);
      try {
        const data = await fetchTeacherPortalOverview(session.accessToken);
        setOverview(data);

        const firstAssignment = data.assignments[0];
        if (firstAssignment) {
          setSelectedAttAssignmentId((prev) =>
            data.assignments.some((a) => a.id === prev) ? prev : firstAssignment.id
          );
          setSelectedMarksAssignmentId((prev) =>
            data.assignments.some((a) => a.id === prev) ? prev : firstAssignment.id
          );
        }
      } catch (err: unknown) {
        setError(
          err instanceof Error
            ? err.message
            : "Unable to load Teacher Portal data."
        );
      } finally {
        setLoading(false);
        setRefreshing(false);
      }
    },
    [session.accessToken]
  );

  useEffect(() => {
    loadOverview(false);
  }, [loadOverview]);

  const assignments = overview?.assignments ?? [];
  const allStudents = overview?.students ?? [];
  const attendanceSessions = overview?.attendanceSessions ?? [];
  const assessmentComponents = overview?.assessmentComponents ?? [];
  const assessmentResults = overview?.assessmentResults ?? [];
  const examinations = overview?.examinations ?? [];

  const selectedAttAssignment: TeacherAssignmentItemDto | undefined = useMemo(
    () => assignments.find((a) => a.id === selectedAttAssignmentId) ?? assignments[0],
    [assignments, selectedAttAssignmentId]
  );

  const selectedMarksAssignment: TeacherAssignmentItemDto | undefined = useMemo(
    () => assignments.find((a) => a.id === selectedMarksAssignmentId) ?? assignments[0],
    [assignments, selectedMarksAssignmentId]
  );

  const filterRosterForAssignment = useCallback(
    (assignment?: TeacherAssignmentItemDto): TeacherRosterStudentDto[] => {
      if (!assignment) return [];
      return allStudents.filter(
        (st) =>
          st.academicUnitId === assignment.academicUnitId &&
          (!assignment.academicYearId || st.academicYearId === assignment.academicYearId)
      );
    },
    [allStudents]
  );

  const attendanceRoster = useMemo(
    () => filterRosterForAssignment(selectedAttAssignment),
    [filterRosterForAssignment, selectedAttAssignment]
  );

  const marksRoster = useMemo(
    () => filterRosterForAssignment(selectedMarksAssignment),
    [filterRosterForAssignment, selectedMarksAssignment]
  );

  const availableComponents: AssessmentComponentDto[] = useMemo(() => {
    if (!selectedMarksAssignment) return assessmentComponents;
    const bySubject = assessmentComponents.filter(
      (c) => c.subjectId === selectedMarksAssignment.subjectId
    );
    return bySubject.length > 0 ? bySubject : assessmentComponents;
  }, [assessmentComponents, selectedMarksAssignment]);

  useEffect(() => {
    if (availableComponents.length === 0) {
      setSelectedComponentId("");
      return;
    }
    setSelectedComponentId((prev) =>
      availableComponents.some((c) => c.id === prev)
        ? prev
        : availableComponents[0].id
    );
  }, [availableComponents]);

  const selectedComponent = useMemo(
    () => availableComponents.find((c) => c.id === selectedComponentId) ?? availableComponents[0],
    [availableComponents, selectedComponentId]
  );

  // Initialize attendance defaults when assignment roster changes
  useEffect(() => {
    setAttendanceMap((prev) => {
      const next: Record<string, AttendanceStatus> = {};
      for (const student of attendanceRoster) {
        next[student.studentId] = prev[student.studentId] ?? "PRESENT";
      }
      return next;
    });
  }, [attendanceRoster]);

  // Pre-fill existing entered marks when component or roster changes
  useEffect(() => {
    if (!selectedComponent) {
      setMarksInputs({});
      return;
    }
    const existingByEnrollment: Record<string, string> = {};
    for (const res of assessmentResults) {
      if (res.assessmentComponentId === selectedComponent.id) {
        existingByEnrollment[res.enrollmentId] = String(res.marksObtained);
      }
    }
    setMarksInputs(existingByEnrollment);
  }, [selectedComponent, assessmentResults]);

  const handleToggleStudentAttendance = (studentId: string) => {
    setAttendanceMap((prev) => ({
      ...prev,
      [studentId]: nextAttendanceStatus(prev[studentId] ?? "PRESENT"),
    }));
  };

  const handleMarkAllPresent = () => {
    const next: Record<string, AttendanceStatus> = {};
    for (const st of attendanceRoster) {
      next[st.studentId] = "PRESENT";
    }
    setAttendanceMap(next);
  };

  const handleSubmitAttendance = async () => {
    if (!selectedAttAssignment) {
      Alert.alert("No Class Selected", "Select an assigned class before saving attendance.");
      return;
    }
    if (attendanceRoster.length === 0) {
      Alert.alert("Empty Roster", "There are no enrolled students in this class.");
      return;
    }
    const trimmedDate = sessionDate.trim();
    if (!/^\d{4}-\d{2}-\d{2}$/.test(trimmedDate)) {
      Alert.alert("Invalid Date", "Enter a valid date in YYYY-MM-DD format.");
      return;
    }

    setSavingAttendance(true);
    try {
      const created = await createTeacherAttendanceSession(session.accessToken, {
        academicUnitId: selectedAttAssignment.academicUnitId,
        academicPeriodId: selectedAttAssignment.academicPeriodId ?? undefined,
        subjectId: selectedAttAssignment.subjectId,
        sessionDate: trimmedDate,
        sessionType,
      });

      const summary = await submitTeacherAttendanceRecords(
        session.accessToken,
        created.id,
        {
          entries: attendanceRoster.map((st) => ({
            studentId: st.studentId,
            status: attendanceMap[st.studentId] ?? "PRESENT",
          })),
          markSessionCompleted: true,
        }
      );

      Alert.alert(
        "Attendance Saved",
        `Recorded ${summary.totalStudents} students (${summary.presentCount} Present, ${summary.absentCount} Absent, ${summary.lateCount} Late, ${summary.excusedCount} Excused).`
      );
      await loadOverview(true);
    } catch (err: unknown) {
      Alert.alert(
        "Attendance Failed",
        err instanceof Error ? err.message : "Could not save attendance session."
      );
    } finally {
      setSavingAttendance(false);
    }
  };

  const handleSubmitMarks = async () => {
    if (!selectedMarksAssignment || !selectedComponent) {
      Alert.alert(
        "Missing Selection",
        "Select a subject assignment and assessment component first."
      );
      return;
    }

    const maxScore = Number(selectedComponent.maximumMarks);
    const submissions: Array<{ enrollmentId: string; marksObtained: number }> = [];

    for (const student of marksRoster) {
      const raw = (marksInputs[student.enrollmentId] ?? "").trim();
      if (!raw) continue;
      const numeric = Number(raw);
      if (Number.isNaN(numeric) || numeric < 0 || numeric > maxScore) {
        Alert.alert(
          "Invalid Mark",
          `Score for ${student.firstName} ${student.lastName} must be between 0 and ${maxScore}.`
        );
        return;
      }
      submissions.push({
        enrollmentId: student.enrollmentId,
        marksObtained: numeric,
      });
    }

    if (submissions.length === 0) {
      Alert.alert("No Marks Entered", "Enter at least one student score before submitting.");
      return;
    }

    const matchingExam = examinations.find(
      (ex) =>
        ex.subjectId === selectedMarksAssignment.subjectId &&
        (!ex.academicUnitId || ex.academicUnitId === selectedMarksAssignment.academicUnitId) &&
        (!selectedComponent.academicPeriodId ||
          ex.academicPeriodId === selectedComponent.academicPeriodId)
    );

    setSavingMarks(true);
    try {
      for (const item of submissions) {
        await enterTeacherMarks(session.accessToken, {
          enrollmentId: item.enrollmentId,
          assessmentComponentId: selectedComponent.id,
          examinationId: matchingExam?.id ?? undefined,
          marksObtained: item.marksObtained,
        });
      }
      Alert.alert(
        "Marks Submitted",
        `Saved ${submissions.length} mark${submissions.length === 1 ? "" : "s"} for ${selectedComponent.componentName}.`
      );
      await loadOverview(true);
    } catch (err: unknown) {
      Alert.alert(
        "Marks Submission Failed",
        err instanceof Error ? err.message : "Unable to save marks."
      );
    } finally {
      setSavingMarks(false);
    }
  };

  const schoolName = session.user.institution?.name || "Registered School";
  const teacherFullName = overview?.teacher
    ? `${overview.teacher.firstName} ${overview.teacher.lastName}`.trim()
    : `${session.user.firstName} ${session.user.lastName}`.trim();
  const staffNumber = overview?.teacher?.staffNumber || session.user.username || "TEACHER";

  const activeAssignmentsCount = assignments.filter(
    (a) => a.status.toUpperCase() === "ACTIVE"
  ).length;

  return (
    <SafeAreaView style={styles.safeArea}>
      {/* Top Royal Blue Header */}
      <View style={styles.header}>
        <View style={styles.headerLeft}>
          <Text style={styles.schoolName} numberOfLines={1}>
            {schoolName}
          </Text>
          <Text style={styles.userTitle} numberOfLines={1}>
            {teacherFullName}
          </Text>
          <Text style={styles.userMeta}>
            Teacher Portal • Staff ID: {staffNumber}
          </Text>
        </View>
        <View style={{ flexDirection: "row", alignItems: "center", gap: 8 }}>
          <TouchableOpacity
            style={styles.pwdBtn}
            onPress={() => setShowFeedbackModal(true)}
          >
            <Text style={styles.pwdBtnText}>Feedback</Text>
          </TouchableOpacity>
          <TouchableOpacity
            style={styles.pwdBtn}
            onPress={() => setShowPwdModal(true)}
          >
            <Text style={styles.pwdBtnText}>Password</Text>
          </TouchableOpacity>
          <TouchableOpacity style={styles.logoutBtn} onPress={onLogout}>
            <Text style={styles.logoutBtnText}>Logout</Text>
          </TouchableOpacity>
        </View>
      </View>

      <ChangePasswordModal
        visible={showPwdModal}
        accessToken={session.accessToken}
        onClose={() => setShowPwdModal(false)}
      />

      <FeedbackModal
        visible={showFeedbackModal}
        accessToken={session.accessToken}
        onClose={() => setShowFeedbackModal(false)}
      />

      {/* Navigation Tabs */}
      <View style={styles.tabBar}>
        {(
          [
            { key: "CLASSES", label: "Classes" },
            { key: "ATTENDANCE", label: "Attendance" },
            { key: "MARKS", label: "Marks" },
          ] as const
        ).map((tab) => {
          const active = activeTab === tab.key;
          return (
            <TouchableOpacity
              key={tab.key}
              style={[styles.tabBtn, active && styles.tabBtnActive]}
              onPress={() => setActiveTab(tab.key)}
            >
              <Text style={[styles.tabText, active && styles.tabTextActive]}>
                {tab.label}
              </Text>
            </TouchableOpacity>
          );
        })}
      </View>

      {loading && !overview ? (
        <View style={styles.centerBox}>
          <ActivityIndicator size="large" color="#0d47a1" />
          <Text style={styles.mutedText}>Loading Teacher Portal...</Text>
        </View>
      ) : error && !overview ? (
        <View style={styles.centerBox}>
          <Text style={styles.errorText}>{error}</Text>
          <TouchableOpacity style={styles.primaryBtn} onPress={() => loadOverview(false)}>
            <Text style={styles.primaryBtnText}>Retry</Text>
          </TouchableOpacity>
        </View>
      ) : (
        <ScrollView
          style={styles.body}
          contentContainerStyle={styles.bodyContent}
          refreshControl={
            <RefreshControl
              refreshing={refreshing}
              onRefresh={() => loadOverview(true)}
              tintColor="#0d47a1"
            />
          }
        >
          {/* KPI Summary Row */}
          <View style={styles.kpiRow}>
            <View style={[styles.kpiCard, styles.kpiBlue]}>
              <Text style={styles.kpiValue}>
                {activeAssignmentsCount || assignments.length}
              </Text>
              <Text style={styles.kpiLabel}>Active Assignments</Text>
            </View>
            <View style={[styles.kpiCard, styles.kpiRed]}>
              <Text style={styles.kpiValue}>{allStudents.length}</Text>
              <Text style={styles.kpiLabel}>Enrolled Students</Text>
            </View>
            <View style={[styles.kpiCard, styles.kpiNavy]}>
              <Text style={styles.kpiValue}>{attendanceSessions.length}</Text>
              <Text style={styles.kpiLabel}>Attendance Sessions</Text>
            </View>
          </View>

          {activeTab === "CLASSES" && (
            <>
              <View style={styles.card}>
                <Text style={styles.cardTitle}>
                  Assigned Classes & Subjects ({assignments.length})
                </Text>
                {assignments.length === 0 ? (
                  <Text style={styles.mutedText}>
                    No teaching assignments linked to your account yet.
                  </Text>
                ) : (
                  assignments.map((a) => {
                    const pill = statusPillStyle(a.status);
                    return (
                      <View key={a.id} style={styles.listRow}>
                        <View style={styles.listRowMain}>
                          <Text style={styles.rowTitle}>
                            {a.unitName} ({a.unitCode})
                            {a.streamName ? ` • ${a.streamName}` : ""}
                          </Text>
                          <Text style={styles.rowSubtitle}>
                            {a.subjectName} [{a.subjectCode}] • {a.yearName}
                            {a.periodName ? ` (${a.periodName})` : ""}
                          </Text>
                          <Text style={styles.rowMeta}>
                            Enrolled Students: {a.enrolledStudentCount}
                          </Text>
                        </View>
                        <View style={[styles.badge, { backgroundColor: pill.bg }]}>
                          <Text style={[styles.badgeText, { color: pill.text }]}>
                            {a.status}
                          </Text>
                        </View>
                      </View>
                    );
                  })
                )}
              </View>

              <View style={styles.card}>
                <Text style={styles.cardTitle}>
                  Recent Attendance Sessions ({attendanceSessions.length})
                </Text>
                {attendanceSessions.length === 0 ? (
                  <Text style={styles.mutedText}>
                    No attendance sessions recorded yet.
                  </Text>
                ) : (
                  attendanceSessions.slice(0, 15).map((s) => {
                    const pill = statusPillStyle(s.status);
                    return (
                      <View key={s.id} style={styles.listRow}>
                        <View style={styles.listRowMain}>
                          <Text style={styles.rowTitle}>
                            {s.unitLabel}
                            {s.subjectLabel ? ` • ${s.subjectLabel}` : ""}
                          </Text>
                          <Text style={styles.rowSubtitle}>
                            {s.sessionDate} • {s.sessionType}
                          </Text>
                          <Text style={styles.rowMeta}>
                            P: {s.presentCount}  A: {s.absentCount}  L: {s.lateCount}  E:{" "}
                            {s.excusedCount}  ({Number(s.attendancePercentage || 0).toFixed(0)}%)
                          </Text>
                        </View>
                        <View style={[styles.badge, { backgroundColor: pill.bg }]}>
                          <Text style={[styles.badgeText, { color: pill.text }]}>
                            {s.status}
                          </Text>
                        </View>
                      </View>
                    );
                  })
                )}
              </View>
            </>
          )}

          {activeTab === "ATTENDANCE" && (
            <View style={styles.card}>
              <Text style={styles.cardTitle}>Take Class Attendance</Text>
              <Text style={styles.fieldLabel}>Select Class Assignment</Text>
              <ScrollView
                horizontal
                showsHorizontalScrollIndicator={false}
                style={styles.chipScroll}
              >
                {assignments.map((a) => {
                  const selected = selectedAttAssignment?.id === a.id;
                  return (
                    <TouchableOpacity
                      key={a.id}
                      style={[styles.chip, selected && styles.chipActive]}
                      onPress={() => setSelectedAttAssignmentId(a.id)}
                    >
                      <Text style={[styles.chipText, selected && styles.chipTextActive]}>
                        {a.unitName} • {a.subjectCode}
                      </Text>
                    </TouchableOpacity>
                  );
                })}
              </ScrollView>

              <View style={styles.inlineInputs}>
                <View style={styles.flexHalf}>
                  <Text style={styles.fieldLabel}>Session Date (YYYY-MM-DD)</Text>
                  <TextInput
                    style={styles.input}
                    value={sessionDate}
                    onChangeText={setSessionDate}
                    placeholder="2026-12-15"
                    autoCapitalize="none"
                  />
                </View>
              </View>

              <Text style={styles.fieldLabel}>Session Type</Text>
              <ScrollView
                horizontal
                showsHorizontalScrollIndicator={false}
                style={styles.chipScroll}
              >
                {SESSION_TYPES.map((type) => {
                  const selected = sessionType === type;
                  return (
                    <TouchableOpacity
                      key={type}
                      style={[styles.chip, selected && styles.chipActive]}
                      onPress={() => setSessionType(type)}
                    >
                      <Text style={[styles.chipText, selected && styles.chipTextActive]}>
                        {type}
                      </Text>
                    </TouchableOpacity>
                  );
                })}
              </ScrollView>

              <View style={styles.rosterHeader}>
                <Text style={styles.sectionSubTitle}>
                  Student Roster ({attendanceRoster.length}) — Tap row to cycle status
                </Text>
                <TouchableOpacity
                  style={styles.outlineBtn}
                  onPress={handleMarkAllPresent}
                >
                  <Text style={styles.outlineBtnText}>Mark All Present</Text>
                </TouchableOpacity>
              </View>

              {attendanceRoster.length === 0 ? (
                <Text style={styles.mutedText}>
                  No enrolled students found for the selected assignment.
                </Text>
              ) : (
                attendanceRoster.map((st) => {
                  const currentStatus = attendanceMap[st.studentId] ?? "PRESENT";
                  const pill = statusPillStyle(currentStatus);
                  return (
                    <TouchableOpacity
                      key={st.enrollmentId}
                      style={styles.rosterRow}
                      onPress={() => handleToggleStudentAttendance(st.studentId)}
                    >
                      <View style={styles.listRowMain}>
                        <Text style={styles.rowTitle}>
                          {st.firstName} {st.lastName}
                        </Text>
                        <Text style={styles.rowMeta}>
                          {st.admissionNumber}
                          {st.rollNumber ? ` • Roll #${st.rollNumber}` : ""}
                        </Text>
                      </View>
                      <View style={[styles.badge, { backgroundColor: pill.bg }]}>
                        <Text style={[styles.badgeText, { color: pill.text }]}>
                          {currentStatus}
                        </Text>
                      </View>
                    </TouchableOpacity>
                  );
                })
              )}

              <TouchableOpacity
                style={[styles.primaryBtn, savingAttendance && styles.disabledBtn]}
                onPress={handleSubmitAttendance}
                disabled={savingAttendance}
              >
                {savingAttendance ? (
                  <ActivityIndicator color="#ffffff" />
                ) : (
                  <Text style={styles.primaryBtnText}>Submit Attendance Session</Text>
                )}
              </TouchableOpacity>
            </View>
          )}

          {activeTab === "MARKS" && (
            <View style={styles.card}>
              <Text style={styles.cardTitle}>Enter Student Marks</Text>

              <Text style={styles.fieldLabel}>1. Select Subject Assignment</Text>
              <ScrollView
                horizontal
                showsHorizontalScrollIndicator={false}
                style={styles.chipScroll}
              >
                {assignments.map((a) => {
                  const selected = selectedMarksAssignment?.id === a.id;
                  return (
                    <TouchableOpacity
                      key={a.id}
                      style={[styles.chip, selected && styles.chipActive]}
                      onPress={() => setSelectedMarksAssignmentId(a.id)}
                    >
                      <Text style={[styles.chipText, selected && styles.chipTextActive]}>
                        {a.unitName} • {a.subjectName}
                      </Text>
                    </TouchableOpacity>
                  );
                })}
              </ScrollView>

              <Text style={styles.fieldLabel}>2. Select Assessment Component</Text>
              {availableComponents.length === 0 ? (
                <Text style={styles.mutedText}>
                  No assessment components configured for this subject yet.
                </Text>
              ) : (
                <ScrollView
                  horizontal
                  showsHorizontalScrollIndicator={false}
                  style={styles.chipScroll}
                >
                  {availableComponents.map((comp) => {
                    const selected = selectedComponent?.id === comp.id;
                    return (
                      <TouchableOpacity
                        key={comp.id}
                        style={[styles.chip, selected && styles.chipActive]}
                        onPress={() => setSelectedComponentId(comp.id)}
                      >
                        <Text
                          style={[styles.chipText, selected && styles.chipTextActive]}
                        >
                          {comp.componentName} (Max {comp.maximumMarks})
                        </Text>
                      </TouchableOpacity>
                    );
                  })}
                </ScrollView>
              )}

              {selectedComponent ? (
                <Text style={styles.helperCaption}>
                  Enter numeric scores between 0 and {selectedComponent.maximumMarks} (Weight:{" "}
                  {selectedComponent.weightingPercentage}%).
                </Text>
              ) : null}

              {marksRoster.length === 0 ? (
                <Text style={styles.mutedText}>
                  No enrolled students in this class assignment.
                </Text>
              ) : (
                marksRoster.map((st) => (
                  <View key={st.enrollmentId} style={styles.markRow}>
                    <View style={styles.listRowMain}>
                      <Text style={styles.rowTitle}>
                        {st.firstName} {st.lastName}
                      </Text>
                      <Text style={styles.rowMeta}>{st.admissionNumber}</Text>
                    </View>
                    <TextInput
                      style={styles.markInput}
                      keyboardType="decimal-pad"
                      placeholder={
                        selectedComponent ? `0-${selectedComponent.maximumMarks}` : "Score"
                      }
                      placeholderTextColor="#8ca0b8"
                      value={marksInputs[st.enrollmentId] ?? ""}
                      onChangeText={(val) =>
                        setMarksInputs((prev) => ({ ...prev, [st.enrollmentId]: val }))
                      }
                      editable={!savingMarks}
                    />
                  </View>
                ))
              )}

              <TouchableOpacity
                style={[styles.primaryBtn, savingMarks && styles.disabledBtn]}
                onPress={handleSubmitMarks}
                disabled={savingMarks || !selectedComponent}
              >
                {savingMarks ? (
                  <ActivityIndicator color="#ffffff" />
                ) : (
                  <Text style={styles.primaryBtnText}>Save Entered Marks</Text>
                )}
              </TouchableOpacity>
            </View>
          )}
        </ScrollView>
      )}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safeArea: {
    flex: 1,
    backgroundColor: "#eef4fc",
  },
  header: {
    backgroundColor: "#041d4d",
    paddingHorizontal: 18,
    paddingTop: 14,
    paddingBottom: 16,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
  },
  headerLeft: {
    flex: 1,
    paddingRight: 12,
  },
  schoolName: {
    color: "#90caf9",
    fontSize: 12,
    fontWeight: "700",
    textTransform: "uppercase",
    letterSpacing: 0.6,
  },
  userTitle: {
    color: "#ffffff",
    fontSize: 19,
    fontWeight: "900",
    marginTop: 2,
  },
  userMeta: {
    color: "rgba(255,255,255,0.82)",
    fontSize: 12,
    marginTop: 2,
  },
  logoutBtn: {
    backgroundColor: "#d32f2f",
    paddingHorizontal: 14,
    paddingVertical: 8,
    borderRadius: 999,
  },
  logoutBtnText: {
    color: "#ffffff",
    fontWeight: "800",
    fontSize: 12.5,
  },
  pwdBtn: {
    backgroundColor: "rgba(255,255,255,0.18)",
    borderWidth: 1,
    borderColor: "rgba(255,255,255,0.45)",
    paddingHorizontal: 11,
    paddingVertical: 7,
    borderRadius: 999,
  },
  pwdBtnText: {
    color: "#ffffff",
    fontWeight: "800",
    fontSize: 12,
  },
  tabBar: {
    flexDirection: "row",
    backgroundColor: "#ffffff",
    padding: 8,
    gap: 8,
    borderBottomWidth: 1,
    borderBottomColor: "#d7e4f5",
  },
  tabBtn: {
    flex: 1,
    paddingVertical: 10,
    borderRadius: 12,
    backgroundColor: "#eef4fc",
    alignItems: "center",
  },
  tabBtnActive: {
    backgroundColor: "#0d47a1",
  },
  tabText: {
    fontSize: 13,
    fontWeight: "700",
    color: "#0b2e6b",
  },
  tabTextActive: {
    color: "#ffffff",
  },
  body: {
    flex: 1,
  },
  bodyContent: {
    padding: 14,
    paddingBottom: 28,
    gap: 14,
  },
  kpiRow: {
    flexDirection: "row",
    gap: 10,
  },
  kpiCard: {
    flex: 1,
    borderRadius: 16,
    paddingVertical: 14,
    paddingHorizontal: 10,
    alignItems: "center",
  },
  kpiBlue: {
    backgroundColor: "#0d47a1",
  },
  kpiRed: {
    backgroundColor: "#d32f2f",
  },
  kpiNavy: {
    backgroundColor: "#041d4d",
  },
  kpiValue: {
    color: "#ffffff",
    fontSize: 22,
    fontWeight: "900",
  },
  kpiLabel: {
    color: "rgba(255,255,255,0.9)",
    fontSize: 11,
    fontWeight: "700",
    textAlign: "center",
    marginTop: 4,
  },
  card: {
    backgroundColor: "#ffffff",
    borderRadius: 16,
    padding: 16,
    borderWidth: 1,
    borderColor: "#d7e4f5",
  },
  cardTitle: {
    fontSize: 16,
    fontWeight: "800",
    color: "#041d4d",
    marginBottom: 12,
  },
  fieldLabel: {
    fontSize: 12.5,
    fontWeight: "700",
    color: "#0b2e6b",
    marginBottom: 6,
    marginTop: 6,
  },
  chipScroll: {
    marginBottom: 10,
  },
  chip: {
    backgroundColor: "#edf3fc",
    borderColor: "#cbdcf2",
    borderWidth: 1,
    borderRadius: 999,
    paddingHorizontal: 14,
    paddingVertical: 8,
    marginRight: 8,
  },
  chipActive: {
    backgroundColor: "#0d47a1",
    borderColor: "#0d47a1",
  },
  chipText: {
    fontSize: 12.5,
    fontWeight: "700",
    color: "#0b2e6b",
  },
  chipTextActive: {
    color: "#ffffff",
  },
  inlineInputs: {
    flexDirection: "row",
    gap: 10,
    marginBottom: 6,
  },
  flexHalf: {
    flex: 1,
  },
  input: {
    borderWidth: 1.5,
    borderColor: "#cfdff2",
    backgroundColor: "#f8fbff",
    borderRadius: 10,
    paddingHorizontal: 12,
    paddingVertical: 9,
    fontSize: 13.5,
    color: "#041d4d",
  },
  rosterHeader: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    marginTop: 8,
    marginBottom: 10,
    gap: 8,
  },
  sectionSubTitle: {
    flex: 1,
    fontSize: 12.5,
    fontWeight: "700",
    color: "#365070",
  },
  outlineBtn: {
    borderWidth: 1.5,
    borderColor: "#0d47a1",
    borderRadius: 999,
    paddingHorizontal: 12,
    paddingVertical: 6,
    backgroundColor: "#eef5ff",
  },
  outlineBtnText: {
    color: "#0d47a1",
    fontSize: 12,
    fontWeight: "800",
  },
  listRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingVertical: 11,
    borderBottomWidth: 1,
    borderBottomColor: "#edf2f9",
    gap: 10,
  },
  rosterRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    backgroundColor: "#f7faff",
    borderWidth: 1,
    borderColor: "#dce8f8",
    borderRadius: 12,
    paddingHorizontal: 12,
    paddingVertical: 11,
    marginBottom: 8,
    gap: 10,
  },
  markRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingVertical: 9,
    borderBottomWidth: 1,
    borderBottomColor: "#edf2f9",
    gap: 10,
  },
  markInput: {
    width: 92,
    borderWidth: 1.5,
    borderColor: "#c5daf5",
    backgroundColor: "#f8fbff",
    borderRadius: 10,
    paddingHorizontal: 10,
    paddingVertical: 8,
    textAlign: "center",
    fontSize: 14,
    fontWeight: "700",
    color: "#041d4d",
  },
  listRowMain: {
    flex: 1,
  },
  rowTitle: {
    fontSize: 14,
    fontWeight: "800",
    color: "#041d4d",
  },
  rowSubtitle: {
    fontSize: 12.5,
    color: "#3d5675",
    marginTop: 2,
  },
  rowMeta: {
    fontSize: 12,
    color: "#607794",
    marginTop: 2,
  },
  badge: {
    paddingHorizontal: 10,
    paddingVertical: 5,
    borderRadius: 999,
  },
  badgeText: {
    fontSize: 11,
    fontWeight: "800",
  },
  helperCaption: {
    fontSize: 12,
    color: "#4d6788",
    marginBottom: 10,
  },
  primaryBtn: {
    backgroundColor: "#0d47a1",
    borderRadius: 999,
    paddingVertical: 13,
    alignItems: "center",
    marginTop: 14,
  },
  disabledBtn: {
    opacity: 0.65,
  },
  primaryBtnText: {
    color: "#ffffff",
    fontSize: 14.5,
    fontWeight: "800",
  },
  centerBox: {
    flex: 1,
    alignItems: "center",
    justifyContent: "center",
    padding: 24,
    gap: 12,
  },
  mutedText: {
    fontSize: 13,
    color: "#5f7694",
  },
  errorText: {
    fontSize: 13.5,
    color: "#d32f2f",
    fontWeight: "700",
    textAlign: "center",
  },
});
