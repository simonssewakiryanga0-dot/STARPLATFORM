import React, { useCallback, useEffect, useMemo, useState } from "react";
import {
  ActivityIndicator,
  Alert,
  Image,
  RefreshControl,
  SafeAreaView,
  ScrollView,
  StyleSheet,
  Text,
  TouchableOpacity,
  View,
} from "react-native";
import * as Sharing from "expo-sharing";
import {
  AuthResponseData,
  StudentPortalOverviewDto,
  downloadAuthenticatedPdf,
  fetchStudentPortalOverview,
  getStoredAccessToken,
  getStudentOwnPhotoUrl,
  getStudentPaymentReceiptPdfUrl,
  getStudentReportCardPdfUrl,
} from "../api/starApi";

interface Props {
  session: AuthResponseData;
  onLogout: () => void;
}

type StudentTab = "RESULTS" | "ATTENDANCE" | "FEES" | "LIBRARY";

function formatUgx(amount: number | null | undefined, currency = "UGX"): string {
  const num = Number(amount ?? 0);
  const rounded = Math.round(Number.isFinite(num) ? num : 0);
  return `${currency} ${rounded.toLocaleString("en-US")}`;
}

function pillColors(status: string): { bg: string; text: string } {
  switch (status.toUpperCase()) {
    case "PRESENT":
    case "PASS":
    case "PAID":
    case "RETURNED":
    case "PUBLISHED":
    case "ACTIVE":
      return { bg: "#e6f4ea", text: "#1b873f" };
    case "ABSENT":
    case "FAIL":
    case "UNPAID":
    case "OVERDUE":
      return { bg: "#ffebee", text: "#d32f2f" };
    case "LATE":
    case "PARTIALLY_PAID":
    case "BORROWED":
    case "ISSUED":
      return { bg: "#fff4e5", text: "#c76c00" };
    default:
      return { bg: "#e6f0ff", text: "#0d47a1" };
  }
}

export function StudentPortalScreen({ session, onLogout }: Props) {
  const [activeTab, setActiveTab] = useState<StudentTab>("RESULTS");
  const [overview, setOverview] = useState<StudentPortalOverviewDto | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [photoFailed, setPhotoFailed] = useState(false);
  const [downloadingPdfKey, setDownloadingPdfKey] = useState<string | null>(null);

  const loadOverview = useCallback(
    async (isRefresh = false) => {
      if (isRefresh) {
        setRefreshing(true);
      } else {
        setLoading(true);
      }
      setError(null);
      try {
        const data = await fetchStudentPortalOverview(session.accessToken);
        setOverview(data);
        setPhotoFailed(false);
      } catch (err: unknown) {
        setError(
          err instanceof Error
            ? err.message
            : "Unable to load Student Portal data."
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

  const activeEnrollment = useMemo(() => {
    const list = overview?.enrollments ?? [];
    return (
      list.find((e) => e.enrollmentStatus.toUpperCase() === "ACTIVE") ?? list[0]
    );
  }, [overview]);

  const averageScore = useMemo(() => {
    const results = overview?.results ?? [];
    if (results.length === 0) return 0;
    const sum = results.reduce((acc, r) => acc + Number(r.totalScore ?? 0), 0);
    return Math.round((sum / results.length) * 10) / 10;
  }, [overview]);

  const downloadAndSharePdf = async (
    url: string,
    filename: string,
    label: string,
    key: string
  ) => {
    setDownloadingPdfKey(key);
    try {
      const token = (await getStoredAccessToken()) || session.accessToken;
      if (!token) {
        throw new Error("Session expired. Please sign in again.");
      }
      const downloaded = await downloadAuthenticatedPdf(url, token, filename);
      const canShare = await Sharing.isAvailableAsync();
      if (canShare) {
        await Sharing.shareAsync(downloaded.uri, {
          mimeType: "application/pdf",
          dialogTitle: label,
          UTI: "com.adobe.pdf",
        });
      } else {
        Alert.alert(label, `Saved PDF to:\n${downloaded.uri}`);
      }
    } catch (err: unknown) {
      Alert.alert(
        "Unable to Download PDF",
        err instanceof Error ? err.message : "Failed to download document."
      );
    } finally {
      setDownloadingPdfKey(null);
    }
  };

  const handleOpenReportCard = () => {
    const firstResult = overview?.results?.[0];
    const url = getStudentReportCardPdfUrl(
      activeEnrollment?.id ?? firstResult?.enrollmentId,
      firstResult?.academicPeriodId
    );
    const adm = overview?.student?.admissionNumber || "student";
    downloadAndSharePdf(
      url,
      `report-card-${adm}.pdf`,
      "Official Report Card PDF",
      "report-card"
    );
  };

  const schoolName = session.user.institution?.name || "Registered School";
  const studentName = overview?.student
    ? `${overview.student.firstName} ${overview.student.lastName}`.trim()
    : `${session.user.firstName} ${session.user.lastName}`.trim();
  const admissionNumber =
    overview?.student?.admissionNumber || session.user.username || "STUDENT";
  const activeClassLabel = activeEnrollment
    ? `${activeEnrollment.unitName}${activeEnrollment.streamName ? ` (${activeEnrollment.streamName})` : ""} • ${activeEnrollment.yearName}`
    : "No active class enrollment";

  const attendancePct = Number(overview?.attendance?.attendancePercentage ?? 0);
  const currency = overview?.finance?.currencyCode || "UGX";
  const feeBalance = Number(overview?.finance?.totalBalance ?? 0);
  const activeLoans = Number(overview?.library?.activeLoansCount ?? 0);
  const studentInitials = (
    `${(overview?.student?.firstName || session.user.firstName || "").charAt(0)}${(overview?.student?.lastName || session.user.lastName || "").charAt(0)}`
  ).toUpperCase() || "ST";
  const hasStudentPhoto = Boolean(overview?.student?.profileImageKey) && !photoFailed;

  return (
    <SafeAreaView style={styles.safeArea}>
      {/* Top Royal Blue Header */}
      <View style={styles.header}>
        <View style={styles.headerIdentity}>
          {hasStudentPhoto ? (
            <Image
              source={{
                uri: getStudentOwnPhotoUrl(),
                headers: { Authorization: `Bearer ${session.accessToken}` },
              }}
              style={styles.studentAvatar}
              onError={() => setPhotoFailed(true)}
            />
          ) : (
            <View style={styles.studentAvatarFallback}>
              <Text style={styles.studentAvatarText}>{studentInitials}</Text>
            </View>
          )}
          <View style={styles.headerLeft}>
            <Text style={styles.schoolName} numberOfLines={1}>
              {schoolName}
            </Text>
            <Text style={styles.userTitle} numberOfLines={1}>
              {studentName}
            </Text>
            <Text style={styles.userMeta} numberOfLines={1}>
              Adm No.: {admissionNumber} • {activeClassLabel}
            </Text>
          </View>
        </View>
        <TouchableOpacity style={styles.logoutBtn} onPress={onLogout}>
          <Text style={styles.logoutBtnText}>Logout</Text>
        </TouchableOpacity>
      </View>

      {/* 4-Tab Bar */}
      <View style={styles.tabBar}>
        {(
          [
            { key: "RESULTS", label: "Results" },
            { key: "ATTENDANCE", label: "Attendance" },
            { key: "FEES", label: "Fees" },
            { key: "LIBRARY", label: "Library" },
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
          <Text style={styles.mutedText}>Loading Student Portal...</Text>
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
          {/* 2x2 KPI Summary Grid */}
          <View style={styles.kpiGrid}>
            <View style={[styles.kpiCard, styles.kpiBlue]}>
              <Text style={styles.kpiValue}>{averageScore}%</Text>
              <Text style={styles.kpiLabel}>Average Score</Text>
            </View>
            <View style={[styles.kpiCard, styles.kpiRed]}>
              <Text style={styles.kpiValue}>{attendancePct.toFixed(0)}%</Text>
              <Text style={styles.kpiLabel}>Attendance Rate</Text>
            </View>
            <View style={[styles.kpiCard, styles.kpiNavy]}>
              <Text style={styles.kpiValueSmall} numberOfLines={1}>
                {formatUgx(feeBalance, currency)}
              </Text>
              <Text style={styles.kpiLabel}>Fee Balance Due</Text>
            </View>
            <View style={[styles.kpiCard, styles.kpiBlue]}>
              <Text style={styles.kpiValue}>{activeLoans}</Text>
              <Text style={styles.kpiLabel}>Active Library Loans</Text>
            </View>
          </View>

          {activeTab === "RESULTS" && (
            <View style={styles.card}>
              <View style={styles.cardHeaderRow}>
                <Text style={styles.cardTitle}>
                  Academic Results ({overview?.results.length ?? 0})
                </Text>
                <TouchableOpacity
                  style={styles.pdfBtn}
                  disabled={downloadingPdfKey !== null}
                  onPress={handleOpenReportCard}
                >
                  <Text style={styles.pdfBtnText}>
                    {downloadingPdfKey === "report-card"
                      ? "Downloading..."
                      : "Report Card PDF"}
                  </Text>
                </TouchableOpacity>
              </View>

              {(overview?.results ?? []).length === 0 ? (
                <Text style={styles.mutedText}>
                  No calculated results have been published for your account yet.
                </Text>
              ) : (
                (overview?.results ?? []).map((r) => {
                  const pill = pillColors(r.passStatus || r.status);
                  return (
                    <View key={r.id} style={styles.listRow}>
                      <View style={styles.listRowMain}>
                        <Text style={styles.rowTitle}>
                          {r.subjectName} [{r.subjectCode}]
                        </Text>
                        <Text style={styles.rowSubtitle}>
                          {r.periodName} • {r.className} ({r.yearName})
                        </Text>
                        <Text style={styles.rowMeta}>
                          Score: {r.totalScore} • Grade: {r.gradeLabel || "-"}
                          {r.remarks ? ` • ${r.remarks}` : ""}
                        </Text>
                      </View>
                      <View style={styles.rightStack}>
                        <View style={[styles.badge, { backgroundColor: pill.bg }]}>
                          <Text style={[styles.badgeText, { color: pill.text }]}>
                            {r.passStatus || r.status}
                          </Text>
                        </View>
                        <Text style={styles.subStatus}>{r.status}</Text>
                      </View>
                    </View>
                  );
                })
              )}
            </View>
          )}

          {activeTab === "ATTENDANCE" && (
            <View style={styles.card}>
              <Text style={styles.cardTitle}>
                Attendance History ({overview?.attendance.totalSessions ?? 0} sessions)
              </Text>

              <View style={styles.summaryStrip}>
                <Text style={styles.stripItem}>
                  Present: {overview?.attendance.presentCount ?? 0}
                </Text>
                <Text style={styles.stripItem}>
                  Absent: {overview?.attendance.absentCount ?? 0}
                </Text>
                <Text style={styles.stripItem}>
                  Late: {overview?.attendance.lateCount ?? 0}
                </Text>
                <Text style={styles.stripItem}>
                  Excused: {overview?.attendance.excusedCount ?? 0}
                </Text>
              </View>

              {(overview?.attendance.records ?? []).length === 0 ? (
                <Text style={styles.mutedText}>
                  No attendance records recorded yet.
                </Text>
              ) : (
                (overview?.attendance.records ?? []).map((rec) => {
                  const pill = pillColors(rec.status);
                  return (
                    <View key={rec.id} style={styles.listRow}>
                      <View style={styles.listRowMain}>
                        <Text style={styles.rowTitle}>
                          {rec.sessionDate} • {rec.sessionType}
                        </Text>
                        <Text style={styles.rowSubtitle}>
                          {rec.className || "Class"}
                          {rec.subjectName ? ` • ${rec.subjectName}` : ""}
                        </Text>
                        {rec.remarks ? (
                          <Text style={styles.rowMeta}>{rec.remarks}</Text>
                        ) : null}
                      </View>
                      <View style={[styles.badge, { backgroundColor: pill.bg }]}>
                        <Text style={[styles.badgeText, { color: pill.text }]}>
                          {rec.status}
                        </Text>
                      </View>
                    </View>
                  );
                })
              )}
            </View>
          )}

          {activeTab === "FEES" && (
            <>
              <View style={styles.card}>
                <Text style={styles.cardTitle}>
                  Fee Invoices ({overview?.finance.invoices.length ?? 0})
                </Text>
                <View style={styles.summaryStrip}>
                  <Text style={styles.stripItem}>
                    Billed: {formatUgx(overview?.finance.totalBilled, currency)}
                  </Text>
                  <Text style={styles.stripItem}>
                    Paid: {formatUgx(overview?.finance.totalPaid, currency)}
                  </Text>
                </View>

                {(overview?.finance.invoices ?? []).length === 0 ? (
                  <Text style={styles.mutedText}>
                    No fee invoices issued for your account yet.
                  </Text>
                ) : (
                  (overview?.finance.invoices ?? []).map((inv) => {
                    const statusLabel = inv.overdue ? "OVERDUE" : inv.status;
                    const pill = pillColors(statusLabel);
                    return (
                      <View key={inv.id} style={styles.listRow}>
                        <View style={styles.listRowMain}>
                          <Text style={styles.rowTitle}>
                            {inv.feeCategory} ({inv.invoiceNumber})
                          </Text>
                          <Text style={styles.rowSubtitle}>
                            Total: {formatUgx(inv.totalAmount, inv.currencyCode)} • Paid:{" "}
                            {formatUgx(inv.amountPaid, inv.currencyCode)}
                          </Text>
                          <Text style={styles.rowMeta}>
                            Balance: {formatUgx(inv.balance, inv.currencyCode)}
                            {inv.dueDate ? ` • Due ${inv.dueDate}` : ""}
                          </Text>
                        </View>
                        <View style={[styles.badge, { backgroundColor: pill.bg }]}>
                          <Text style={[styles.badgeText, { color: pill.text }]}>
                            {statusLabel}
                          </Text>
                        </View>
                      </View>
                    );
                  })
                )}
              </View>

              <View style={styles.card}>
                <Text style={styles.cardTitle}>
                  Payment Receipts ({overview?.finance.payments.length ?? 0})
                </Text>
                {(overview?.finance.payments ?? []).length === 0 ? (
                  <Text style={styles.mutedText}>
                    No fee payments recorded yet.
                  </Text>
                ) : (
                  (overview?.finance.payments ?? []).map((pay) => (
                    <View key={pay.id} style={styles.listRow}>
                      <View style={styles.listRowMain}>
                        <Text style={styles.rowTitle}>
                          {pay.receiptNumber} • {formatUgx(pay.amountPaid, pay.currencyCode)}
                        </Text>
                        <Text style={styles.rowSubtitle}>
                          {pay.feeCategory} ({pay.invoiceNumber})
                        </Text>
                        <Text style={styles.rowMeta}>
                          {pay.paymentDate} • {pay.paymentMethod}
                        </Text>
                      </View>
                      <TouchableOpacity
                        style={styles.outlineBtn}
                        disabled={downloadingPdfKey !== null}
                        onPress={() =>
                          downloadAndSharePdf(
                            getStudentPaymentReceiptPdfUrl(pay.id),
                            `receipt-${pay.receiptNumber || pay.id}.pdf`,
                            `Receipt ${pay.receiptNumber}`,
                            pay.id
                          )
                        }
                      >
                        <Text style={styles.outlineBtnText}>
                          {downloadingPdfKey === pay.id ? "Loading..." : "Receipt PDF"}
                        </Text>
                      </TouchableOpacity>
                    </View>
                  ))
                )}
              </View>
            </>
          )}

          {activeTab === "LIBRARY" && (
            <View style={styles.card}>
              <Text style={styles.cardTitle}>
                My Borrowed Books ({overview?.library.borrowings.length ?? 0})
              </Text>
              <View style={styles.summaryStrip}>
                <Text style={styles.stripItem}>
                  Active: {overview?.library.activeLoansCount ?? 0}
                </Text>
                <Text style={styles.stripItem}>
                  Overdue: {overview?.library.overdueLoansCount ?? 0}
                </Text>
                <Text style={styles.stripItem}>
                  Fines: {formatUgx(overview?.library.totalFinesUgx, "UGX")}
                </Text>
              </View>

              {(overview?.library.borrowings ?? []).length === 0 ? (
                <Text style={styles.mutedText}>
                  You have no active or historical library loans.
                </Text>
              ) : (
                (overview?.library.borrowings ?? []).map((loan) => {
                  const statusLabel = loan.overdue
                    ? `OVERDUE (${loan.overdueDays}d)`
                    : loan.status;
                  const pill = pillColors(loan.overdue ? "OVERDUE" : loan.status);
                  return (
                    <View key={loan.id} style={styles.listRow}>
                      <View style={styles.listRowMain}>
                        <Text style={styles.rowTitle}>{loan.resourceTitle}</Text>
                        <Text style={styles.rowSubtitle}>
                          {loan.author || "Unknown Author"} • {loan.resourceType}
                        </Text>
                        <Text style={styles.rowMeta}>
                          Issued: {loan.issueDate} • Due: {loan.dueDate}
                          {loan.fineAmount > 0
                            ? ` • Fine: ${formatUgx(loan.fineAmount, "UGX")}`
                            : ""}
                        </Text>
                      </View>
                      <View style={[styles.badge, { backgroundColor: pill.bg }]}>
                        <Text style={[styles.badgeText, { color: pill.text }]}>
                          {statusLabel}
                        </Text>
                      </View>
                    </View>
                  );
                })
              )}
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
  headerIdentity: {
    flex: 1,
    flexDirection: "row",
    alignItems: "center",
    gap: 12,
  },
  studentAvatar: {
    width: 48,
    height: 48,
    borderRadius: 24,
    borderWidth: 2,
    borderColor: "rgba(255,255,255,0.7)",
    backgroundColor: "#0d47a1",
  },
  studentAvatarFallback: {
    width: 48,
    height: 48,
    borderRadius: 24,
    borderWidth: 2,
    borderColor: "rgba(255,255,255,0.7)",
    backgroundColor: "#0d47a1",
    alignItems: "center",
    justifyContent: "center",
  },
  studentAvatarText: {
    color: "#ffffff",
    fontSize: 16,
    fontWeight: "900",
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
  tabBar: {
    flexDirection: "row",
    backgroundColor: "#ffffff",
    padding: 8,
    gap: 6,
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
    fontSize: 12.5,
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
  kpiGrid: {
    flexDirection: "row",
    flexWrap: "wrap",
    gap: 10,
  },
  kpiCard: {
    width: "48%",
    flexGrow: 1,
    borderRadius: 16,
    paddingVertical: 14,
    paddingHorizontal: 12,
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
  kpiValueSmall: {
    color: "#ffffff",
    fontSize: 17,
    fontWeight: "900",
  },
  kpiLabel: {
    color: "rgba(255,255,255,0.9)",
    fontSize: 11.5,
    fontWeight: "700",
    marginTop: 4,
    textAlign: "center",
  },
  card: {
    backgroundColor: "#ffffff",
    borderRadius: 16,
    padding: 16,
    borderWidth: 1,
    borderColor: "#d7e4f5",
  },
  cardHeaderRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    marginBottom: 12,
    gap: 8,
  },
  cardTitle: {
    fontSize: 16,
    fontWeight: "800",
    color: "#041d4d",
    marginBottom: 8,
  },
  pdfBtn: {
    backgroundColor: "#d32f2f",
    paddingHorizontal: 12,
    paddingVertical: 7,
    borderRadius: 999,
  },
  pdfBtnText: {
    color: "#ffffff",
    fontSize: 12,
    fontWeight: "800",
  },
  summaryStrip: {
    flexDirection: "row",
    flexWrap: "wrap",
    gap: 10,
    backgroundColor: "#f4f8ff",
    borderRadius: 10,
    padding: 10,
    marginBottom: 10,
  },
  stripItem: {
    fontSize: 12,
    fontWeight: "700",
    color: "#0b2e6b",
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
  rightStack: {
    alignItems: "flex-end",
    gap: 4,
  },
  subStatus: {
    fontSize: 10.5,
    fontWeight: "700",
    color: "#607794",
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
  outlineBtn: {
    borderWidth: 1.5,
    borderColor: "#0d47a1",
    borderRadius: 999,
    paddingHorizontal: 11,
    paddingVertical: 6,
    backgroundColor: "#eef5ff",
  },
  outlineBtnText: {
    color: "#0d47a1",
    fontSize: 11.5,
    fontWeight: "800",
  },
  primaryBtn: {
    backgroundColor: "#0d47a1",
    borderRadius: 999,
    paddingHorizontal: 22,
    paddingVertical: 12,
    alignItems: "center",
  },
  primaryBtnText: {
    color: "#ffffff",
    fontSize: 14,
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
