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
  TextInput,
  TouchableOpacity,
  View,
} from "react-native";
import * as Sharing from "expo-sharing";
import {
  AuthResponseData,
  ParentLinkedStudentDto,
  ParentPaymentMethod,
  ParentPortalOverviewDto,
  StudentInvoiceItemDto,
  downloadAuthenticatedPdf,
  fetchParentPortalOverview,
  getParentPaymentReceiptPdfUrl,
  getParentStudentPhotoUrl,
  getSchoolLogoUrl,
  getStoredAccessToken,
  submitParentPayment,
} from "../api/starApi";
import { ChangePasswordModal } from "../components/ChangePasswordModal";
import { FeedbackModal } from "../components/FeedbackModal";

interface Props {
  session: AuthResponseData;
  onLogout: () => void;
}

type ParentTab = "INVOICES" | "PAYMENTS";

function formatUgx(amount: number | null | undefined, currency = "UGX"): string {
  const num = Number(amount ?? 0);
  const rounded = Math.round(Number.isFinite(num) ? num : 0);
  return `${currency} ${rounded.toLocaleString("en-US")}`;
}

function createIdempotencyKey(): string {
  return `mobpay-${Date.now()}-${Math.random().toString(36).slice(2, 12)}`;
}

const PAYMENT_METHODS: { key: ParentPaymentMethod; label: string }[] = [
  { key: "MOBILE_MONEY", label: "Mobile Money" },
  { key: "BANK_TRANSFER", label: "Bank" },
  { key: "ONLINE", label: "Online" },
  { key: "CASH", label: "Cash" },
];

function invoiceBadgeStyle(status: string, overdue: boolean): { bg: string; text: string; label: string } {
  const upper = (status || "").toUpperCase();
  if (upper === "PAID") {
    return { bg: "#e6f4ea", text: "#1b873f", label: "PAID" };
  }
  if (upper === "PARTIAL") {
    return overdue
      ? { bg: "#ffebee", text: "#d32f2f", label: "PARTIAL • OVERDUE" }
      : { bg: "#fff4e5", text: "#c76c00", label: "PARTIALLY PAID" };
  }
  if (overdue) {
    return { bg: "#ffebee", text: "#d32f2f", label: "OVERDUE" };
  }
  return { bg: "#ffebee", text: "#d32f2f", label: upper || "UNPAID" };
}

/**
 * Live Parent Portal Screen (Phase 4).
 * Displays school branding (logo + colors), linked child photo & details,
 * fee balance summary, invoice statuses, payment history, and authenticated PDF receipts.
 */
export function ParentPortalScreen({ session, onLogout }: Props) {
  const [activeTab, setActiveTab] = useState<ParentTab>("INVOICES");
  const [overview, setOverview] = useState<ParentPortalOverviewDto | null>(null);
  const [selectedStudentId, setSelectedStudentId] = useState<string>("");
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [logoFailed, setLogoFailed] = useState(false);
  const [failedPhotos, setFailedPhotos] = useState<Record<string, boolean>>({});
  const [downloadingId, setDownloadingId] = useState<string | null>(null);
  const [showPwdModal, setShowPwdModal] = useState(false);
  const [showFeedbackModal, setShowFeedbackModal] = useState(false);

  // Phase 5: Interactive Fee Payment state (supports full & partial UGX payments with idempotency)
  const [payingInvoice, setPayingInvoice] = useState<StudentInvoiceItemDto | null>(null);
  const [payAmount, setPayAmount] = useState<string>("");
  const [payMethod, setPayMethod] = useState<ParentPaymentMethod>("MOBILE_MONEY");
  const [payRef, setPayRef] = useState<string>("");
  const [payNotes, setPayNotes] = useState<string>("");
  const [idempotencyKey, setIdempotencyKey] = useState<string>(createIdempotencyKey);
  const [submittingPayment, setSubmittingPayment] = useState<boolean>(false);
  const [paymentError, setPaymentError] = useState<string | null>(null);

  const loadOverview = useCallback(
    async (isRefresh = false) => {
      if (isRefresh) {
        setRefreshing(true);
      } else {
        setLoading(true);
      }
      setError(null);
      try {
        const data = await fetchParentPortalOverview(session.accessToken);
        setOverview(data);
        setLogoFailed(false);
        setFailedPhotos({});
        if (data.children.length > 0) {
          setSelectedStudentId((prev) =>
            data.children.some((c) => c.student.id === prev)
              ? prev
              : data.children[0].student.id
          );
        }
      } catch (err: unknown) {
        setError(
          err instanceof Error
            ? err.message
            : "Unable to load Parent Portal data."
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

  const selectedChild: ParentLinkedStudentDto | undefined = useMemo(() => {
    const list = overview?.children ?? [];
    return list.find((c) => c.student.id === selectedStudentId) ?? list[0];
  }, [overview, selectedStudentId]);

  const handleDownloadReceipt = async (paymentId: string, receiptNumber: string) => {
    setDownloadingId(paymentId);
    try {
      const token = (await getStoredAccessToken()) || session.accessToken;
      if (!token) {
        throw new Error("Session expired. Please sign in again.");
      }
      const downloaded = await downloadAuthenticatedPdf(
        getParentPaymentReceiptPdfUrl(paymentId),
        token,
        `receipt-${receiptNumber || paymentId}.pdf`
      );
      const canShare = await Sharing.isAvailableAsync();
      if (canShare) {
        await Sharing.shareAsync(downloaded.uri, {
          mimeType: "application/pdf",
          dialogTitle: `Receipt ${receiptNumber}`,
          UTI: "com.adobe.pdf",
        });
      } else {
        Alert.alert("Receipt Saved", `Saved PDF receipt to:\n${downloaded.uri}`);
      }
    } catch (err: unknown) {
      Alert.alert(
        "Receipt Download Failed",
        err instanceof Error ? err.message : "Could not download receipt PDF."
      );
    } finally {
      setDownloadingId(null);
    }
  };

  const openPayCard = (inv: StudentInvoiceItemDto) => {
    setPayingInvoice(inv);
    setPayAmount(String(Math.round(Number(inv.balance || 0))));
    setPayMethod("MOBILE_MONEY");
    setPayRef("");
    setPayNotes("");
    setPaymentError(null);
    setIdempotencyKey(createIdempotencyKey());
  };

  const handleSubmitPayment = async () => {
    if (!selectedChild || !payingInvoice || submittingPayment) {
      return;
    }
    const parsed = Number(payAmount.replace(/,/g, "").trim());
    if (!Number.isFinite(parsed) || parsed < 1) {
      setPaymentError("Enter a valid payment amount of at least UGX 1.");
      return;
    }
    if (parsed > Number(payingInvoice.balance)) {
      setPaymentError(
        `Amount cannot exceed remaining balance of ${formatUgx(payingInvoice.balance, payingInvoice.currencyCode)}.`
      );
      return;
    }

    setSubmittingPayment(true);
    setPaymentError(null);
    try {
      const token = (await getStoredAccessToken()) || session.accessToken;
      if (!token) {
        throw new Error("Session expired. Please sign in again.");
      }
      const result = await submitParentPayment(token, {
        studentId: selectedChild.student.id,
        invoiceId: payingInvoice.id,
        amount: parsed,
        paymentMethod: payMethod,
        providerReference: payRef.trim() || null,
        idempotencyKey,
        notes: payNotes.trim() || null,
      });

      setPayingInvoice(null);
      setPayAmount("");
      setPayRef("");
      setPayNotes("");
      setIdempotencyKey(createIdempotencyKey());
      await loadOverview(true);

      Alert.alert(
        "Payment Confirmed",
        `Receipt: ${result.receiptNumber}\nAmount Paid: ${formatUgx(result.amountPaid, result.currencyCode)}\nRemaining Balance: ${formatUgx(result.invoiceBalanceRemaining, result.currencyCode)} (${result.invoiceStatus})`,
        [
          { text: "Done", style: "cancel" },
          {
            text: "Download Receipt PDF",
            onPress: () => handleDownloadReceipt(result.paymentId, result.receiptNumber),
          },
        ]
      );
    } catch (err: unknown) {
      // Preserve invoice state and idempotencyKey so safe retries never double-charge
      setPaymentError(
        err instanceof Error
          ? err.message
          : "Payment could not be processed. Invoice balance was unchanged."
      );
    } finally {
      setSubmittingPayment(false);
    }
  };

  const school = overview?.school || session.user.institution;
  const headerBg = school?.loginAccentColor || "#041d4d";
  const primaryColor = school?.primaryColor || "#0d47a1";
  const secondaryColor = school?.secondaryColor || "#d32f2f";
  const schoolName = school?.name || "Registered School";
  const hasLogo = Boolean(school?.logoKey && school?.id) && !logoFailed;

  const childStudent = selectedChild?.student;
  const childFullName = childStudent
    ? `${childStudent.firstName} ${childStudent.lastName}`.trim()
    : "";
  const childInitials = childStudent
    ? `${childStudent.firstName.charAt(0)}${childStudent.lastName.charAt(0)}`.toUpperCase()
    : "ST";
  const hasChildPhoto =
    Boolean(childStudent?.profileImageKey && childStudent?.id) &&
    !failedPhotos[childStudent?.id || ""];

  const curr = selectedChild?.currencyCode || overview?.currencyCode || "UGX";

  return (
    <SafeAreaView style={styles.safeArea}>
      {/* School-Branded Header */}
      <View style={[styles.header, { backgroundColor: headerBg }]}>
        <View style={styles.headerBrandRow}>
          <View style={styles.schoolLogoBox}>
            {hasLogo && school?.id ? (
              <Image
                source={{
                  uri: getSchoolLogoUrl(school.id),
                  headers: { Authorization: `Bearer ${session.accessToken}` },
                }}
                style={styles.schoolLogoImg}
                resizeMode="contain"
                onError={() => setLogoFailed(true)}
              />
            ) : (
              <Text style={[styles.schoolCrestText, { color: primaryColor }]}>
                {(school?.code || "SC").slice(0, 3)}
              </Text>
            )}
          </View>
          <View style={styles.headerTextCol}>
            <Text style={styles.schoolTitle} numberOfLines={1}>
              {schoolName}
            </Text>
            <Text style={styles.parentSub} numberOfLines={1}>
              Parent Portal • {overview?.parentName || session.user.firstName}
            </Text>
          </View>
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
          <TouchableOpacity
            style={[styles.logoutBtn, { backgroundColor: secondaryColor }]}
            onPress={onLogout}
          >
            <Text style={styles.logoutBtnText}>Logout</Text>
          </TouchableOpacity>
        </View>
      </View>

      <ChangePasswordModal
        visible={showPwdModal}
        accessToken={session.accessToken}
        accentColor={primaryColor}
        onClose={() => setShowPwdModal(false)}
      />

      <FeedbackModal
        visible={showFeedbackModal}
        accessToken={session.accessToken}
        accentColor={primaryColor}
        onClose={() => setShowFeedbackModal(false)}
      />

      {loading && !overview ? (
        <View style={styles.centerBox}>
          <ActivityIndicator size="large" color={primaryColor} />
          <Text style={styles.mutedText}>Loading Parent Portal...</Text>
        </View>
      ) : error && !overview ? (
        <View style={styles.centerBox}>
          <Text style={styles.errorText}>{error}</Text>
          <TouchableOpacity
            style={[styles.primaryBtn, { backgroundColor: primaryColor }]}
            onPress={() => loadOverview(false)}
          >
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
              tintColor={primaryColor}
            />
          }
        >
          {/* Multi-Child Switcher */}
          {(overview?.children ?? []).length > 1 ? (
            <ScrollView horizontal showsHorizontalScrollIndicator={false}>
              {(overview?.children ?? []).map((c) => {
                const active = c.student.id === selectedChild?.student.id;
                return (
                  <TouchableOpacity
                    key={c.student.id}
                    style={[
                      styles.childChip,
                      active && { backgroundColor: primaryColor, borderColor: primaryColor },
                    ]}
                    onPress={() => {
                      setSelectedStudentId(c.student.id);
                      setPayingInvoice(null);
                      setPaymentError(null);
                    }}
                  >
                    <Text style={[styles.childChipText, active && styles.childChipTextActive]}>
                      {c.student.firstName} {c.student.lastName}
                    </Text>
                  </TouchableOpacity>
                );
              })}
            </ScrollView>
          ) : null}

          {!selectedChild ? (
            <View style={styles.card}>
              <Text style={styles.cardTitle}>No Linked Students</Text>
              <Text style={styles.mutedText}>
                No student records are currently linked to your parent account. Contact your school administrator to link your child.
              </Text>
            </View>
          ) : (
            <>
              {/* Student Identity Card */}
              <View style={styles.card}>
                <View style={styles.studentCardRow}>
                  {hasChildPhoto && childStudent ? (
                    <Image
                      source={{
                        uri: getParentStudentPhotoUrl(childStudent.id),
                        headers: { Authorization: `Bearer ${session.accessToken}` },
                      }}
                      style={styles.studentPhoto}
                      onError={() =>
                        setFailedPhotos((prev) => ({
                          ...prev,
                          [childStudent.id]: true,
                        }))
                      }
                    />
                  ) : (
                    <View
                      style={[
                        styles.studentPhotoFallback,
                        { backgroundColor: primaryColor },
                      ]}
                    >
                      <Text style={styles.studentPhotoText}>{childInitials}</Text>
                    </View>
                  )}

                  <View style={styles.studentCardInfo}>
                    <Text style={styles.studentName}>{childFullName}</Text>
                    <Text style={styles.studentMeta}>
                      Adm No.: {childStudent?.admissionNumber}
                    </Text>
                    <Text style={styles.studentMeta}>
                      Class: {selectedChild.activeClassName || "Not enrolled"}
                      {selectedChild.academicYearName
                        ? ` • ${selectedChild.academicYearName}`
                        : ""}
                    </Text>
                  </View>
                </View>
              </View>

              {/* Fee Balance Summary */}
              <View style={styles.kpiRow}>
                <View style={[styles.kpiCard, { backgroundColor: primaryColor }]}>
                  <Text style={styles.kpiValue} numberOfLines={1}>
                    {formatUgx(selectedChild.totalBilled, curr)}
                  </Text>
                  <Text style={styles.kpiLabel}>Total Billed</Text>
                </View>
                <View style={[styles.kpiCard, { backgroundColor: "#1b873f" }]}>
                  <Text style={styles.kpiValue} numberOfLines={1}>
                    {formatUgx(selectedChild.totalPaid, curr)}
                  </Text>
                  <Text style={styles.kpiLabel}>Total Paid</Text>
                </View>
                <View style={[styles.kpiCard, { backgroundColor: secondaryColor }]}>
                  <Text style={styles.kpiValue} numberOfLines={1}>
                    {formatUgx(selectedChild.totalBalance, curr)}
                  </Text>
                  <Text style={styles.kpiLabel}>Balance Due</Text>
                </View>
              </View>

              {/* Tabs */}
              <View style={styles.tabRow}>
                {(
                  [
                    { key: "INVOICES", label: `Invoices (${selectedChild.invoices.length})` },
                    { key: "PAYMENTS", label: `Payments (${selectedChild.payments.length})` },
                  ] as const
                ).map((t) => {
                  const active = activeTab === t.key;
                  return (
                    <TouchableOpacity
                      key={t.key}
                      style={[
                        styles.tabBtn,
                        active && { backgroundColor: primaryColor },
                      ]}
                      onPress={() => setActiveTab(t.key)}
                    >
                      <Text style={[styles.tabText, active && styles.tabTextActive]}>
                        {t.label}
                      </Text>
                    </TouchableOpacity>
                  );
                })}
              </View>

              {activeTab === "INVOICES" ? (
                <>
                  {payingInvoice ? (
                    <View style={styles.card}>
                      <View style={styles.payHeaderRow}>
                        <Text style={styles.cardTitle}>
                          Pay Invoice {payingInvoice.invoiceNumber}
                        </Text>
                        <TouchableOpacity
                          onPress={() => {
                            setPayingInvoice(null);
                            setPaymentError(null);
                          }}
                          disabled={submittingPayment}
                        >
                          <Text style={[styles.cancelLink, { color: secondaryColor }]}>Cancel</Text>
                        </TouchableOpacity>
                      </View>
                      <Text style={styles.rowSub}>
                        {payingInvoice.feeCategory} • Balance:{" "}
                        {formatUgx(payingInvoice.balance, payingInvoice.currencyCode)}
                      </Text>

                      {paymentError ? (
                        <View style={styles.errorBox}>
                          <Text style={styles.errorText}>{paymentError}</Text>
                        </View>
                      ) : null}

                      <Text style={styles.inputLabel}>Payment Amount (UGX — Full or Partial)</Text>
                      <TextInput
                        style={styles.input}
                        keyboardType="numeric"
                        value={payAmount}
                        onChangeText={(txt) => {
                          setPayAmount(txt);
                          setIdempotencyKey(createIdempotencyKey());
                        }}
                        placeholder="Enter UGX amount"
                        editable={!submittingPayment}
                      />

                      <View style={styles.quickFillRow}>
                        <TouchableOpacity
                          style={styles.quickFillBtn}
                          disabled={submittingPayment}
                          onPress={() => {
                            setPayAmount(String(Math.round(Number(payingInvoice.balance || 0))));
                            setIdempotencyKey(createIdempotencyKey());
                          }}
                        >
                          <Text style={styles.quickFillText}>Full Balance</Text>
                        </TouchableOpacity>
                        {Number(payingInvoice.balance) >= 2 ? (
                          <TouchableOpacity
                            style={styles.quickFillBtn}
                            disabled={submittingPayment}
                            onPress={() => {
                              setPayAmount(String(Math.floor(Number(payingInvoice.balance) / 2)));
                              setIdempotencyKey(createIdempotencyKey());
                            }}
                          >
                            <Text style={styles.quickFillText}>50% Partial</Text>
                          </TouchableOpacity>
                        ) : null}
                      </View>

                      <Text style={styles.inputLabel}>Payment Method</Text>
                      <View style={styles.methodRow}>
                        {PAYMENT_METHODS.map((m) => {
                          const active = payMethod === m.key;
                          return (
                            <TouchableOpacity
                              key={m.key}
                              style={[
                                styles.methodPill,
                                active && { backgroundColor: primaryColor, borderColor: primaryColor },
                              ]}
                              disabled={submittingPayment}
                              onPress={() => setPayMethod(m.key)}
                            >
                              <Text style={[styles.methodPillText, active && styles.methodPillTextActive]}>
                                {m.label}
                              </Text>
                            </TouchableOpacity>
                          );
                        })}
                      </View>

                      <Text style={styles.inputLabel}>Provider Reference (Optional)</Text>
                      <TextInput
                        style={styles.input}
                        value={payRef}
                        onChangeText={setPayRef}
                        placeholder="e.g. MOMO-2026-88412"
                        editable={!submittingPayment}
                      />

                      <Text style={styles.inputLabel}>Notes (Optional)</Text>
                      <TextInput
                        style={styles.input}
                        value={payNotes}
                        onChangeText={setPayNotes}
                        placeholder="e.g. Term 1 partial installment"
                        editable={!submittingPayment}
                      />

                      <TouchableOpacity
                        style={[
                          styles.primaryBtn,
                          { backgroundColor: primaryColor, marginTop: 12 },
                          submittingPayment && styles.btnDisabled,
                        ]}
                        disabled={submittingPayment}
                        onPress={handleSubmitPayment}
                      >
                        <Text style={styles.primaryBtnText}>
                          {submittingPayment ? "Processing Payment..." : "Confirm & Pay Fees"}
                        </Text>
                      </TouchableOpacity>
                    </View>
                  ) : null}

                  <View style={styles.card}>
                    <Text style={styles.cardTitle}>Fee Invoices</Text>
                    {selectedChild.invoices.length === 0 ? (
                      <Text style={styles.mutedText}>
                        No fee invoices have been issued yet.
                      </Text>
                    ) : (
                      selectedChild.invoices.map((inv) => {
                        const badge = invoiceBadgeStyle(inv.status, inv.overdue);
                        const payable =
                          inv.status !== "PAID" &&
                          inv.status !== "CANCELLED" &&
                          Number(inv.balance || 0) > 0;
                        return (
                          <View key={inv.id} style={styles.listRow}>
                            <View style={styles.listRowMain}>
                              <Text style={styles.rowTitle}>
                                {inv.feeCategory} ({inv.invoiceNumber})
                              </Text>
                              <Text style={styles.rowSub}>
                                Total: {formatUgx(inv.totalAmount, inv.currencyCode)} • Paid:{" "}
                                {formatUgx(inv.amountPaid, inv.currencyCode)}
                              </Text>
                              <Text style={styles.rowMeta}>
                                Balance: {formatUgx(inv.balance, inv.currencyCode)}
                                {inv.dueDate ? ` • Due ${inv.dueDate}` : ""}
                              </Text>
                            </View>
                            <View style={styles.invoiceRightCol}>
                              <View style={[styles.badge, { backgroundColor: badge.bg }]}>
                                <Text style={[styles.badgeText, { color: badge.text }]}>
                                  {badge.label}
                                </Text>
                              </View>
                              {payable ? (
                                <TouchableOpacity
                                  style={[styles.paySmallBtn, { backgroundColor: primaryColor }]}
                                  onPress={() => openPayCard(inv)}
                                >
                                  <Text style={styles.paySmallBtnText}>Pay Now</Text>
                                </TouchableOpacity>
                              ) : null}
                            </View>
                          </View>
                        );
                      })
                    )}
                  </View>
                </>
              ) : (
                <View style={styles.card}>
                  <Text style={styles.cardTitle}>Payment History &amp; Receipts</Text>
                  {selectedChild.payments.length === 0 ? (
                    <Text style={styles.mutedText}>
                      No fee payments recorded yet.
                    </Text>
                  ) : (
                    selectedChild.payments.map((pay) => (
                      <View key={pay.id} style={styles.listRow}>
                        <View style={styles.listRowMain}>
                          <Text style={styles.rowTitle}>
                            {pay.receiptNumber} • {formatUgx(pay.amountPaid, pay.currencyCode)}
                          </Text>
                          <Text style={styles.rowSub}>
                            {pay.feeCategory} ({pay.invoiceNumber})
                          </Text>
                          <Text style={styles.rowMeta}>
                            {pay.paymentDate} • {pay.paymentMethod}
                          </Text>
                        </View>
                        <TouchableOpacity
                          style={[
                            styles.receiptBtn,
                            { borderColor: primaryColor },
                            downloadingId === pay.id && styles.btnDisabled,
                          ]}
                          disabled={downloadingId !== null}
                          onPress={() =>
                            handleDownloadReceipt(pay.id, pay.receiptNumber)
                          }
                        >
                          <Text style={[styles.receiptBtnText, { color: primaryColor }]}>
                            {downloadingId === pay.id ? "Loading..." : "Receipt PDF"}
                          </Text>
                        </TouchableOpacity>
                      </View>
                    ))
                  )}
                </View>
              )}
            </>
          )}
        </ScrollView>
      )}
    </SafeAreaView>
  );
}

const styles = StyleSheet.create({
  safeArea: { flex: 1, backgroundColor: "#eef4fc" },
  header: {
    paddingHorizontal: 16,
    paddingVertical: 14,
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    gap: 10,
  },
  headerBrandRow: { flex: 1, flexDirection: "row", alignItems: "center", gap: 10 },
  schoolLogoBox: {
    width: 44,
    height: 44,
    borderRadius: 10,
    backgroundColor: "#ffffff",
    alignItems: "center",
    justifyContent: "center",
    padding: 4,
    overflow: "hidden",
  },
  schoolLogoImg: { width: "100%", height: "100%" },
  schoolCrestText: { fontSize: 13, fontWeight: "900" },
  headerTextCol: { flex: 1 },
  schoolTitle: { color: "#ffffff", fontSize: 16, fontWeight: "900" },
  parentSub: { color: "rgba(255,255,255,0.85)", fontSize: 12, marginTop: 2 },
  logoutBtn: { paddingHorizontal: 14, paddingVertical: 8, borderRadius: 999 },
  logoutBtnText: { color: "#ffffff", fontWeight: "800", fontSize: 12.5 },
  pwdBtn: {
    backgroundColor: "rgba(255,255,255,0.18)",
    borderWidth: 1,
    borderColor: "rgba(255,255,255,0.45)",
    paddingHorizontal: 11,
    paddingVertical: 7,
    borderRadius: 999,
  },
  pwdBtnText: { color: "#ffffff", fontWeight: "800", fontSize: 12 },
  body: { flex: 1 },
  bodyContent: { padding: 14, paddingBottom: 28, gap: 12 },
  childChip: {
    backgroundColor: "#ffffff",
    borderWidth: 1,
    borderColor: "#c8dcf4",
    borderRadius: 999,
    paddingHorizontal: 14,
    paddingVertical: 8,
    marginRight: 8,
  },
  childChipText: { fontSize: 12.5, fontWeight: "700", color: "#0b2e6b" },
  childChipTextActive: { color: "#ffffff" },
  card: {
    backgroundColor: "#ffffff",
    borderRadius: 16,
    padding: 16,
    borderWidth: 1,
    borderColor: "#d7e4f5",
  },
  cardTitle: { fontSize: 16, fontWeight: "800", color: "#041d4d", marginBottom: 10 },
  studentCardRow: { flexDirection: "row", alignItems: "center", gap: 14 },
  studentPhoto: {
    width: 60,
    height: 60,
    borderRadius: 30,
    borderWidth: 2,
    borderColor: "#cbdcf2",
  },
  studentPhotoFallback: {
    width: 60,
    height: 60,
    borderRadius: 30,
    alignItems: "center",
    justifyContent: "center",
  },
  studentPhotoText: { color: "#ffffff", fontSize: 18, fontWeight: "900" },
  studentCardInfo: { flex: 1 },
  studentName: { fontSize: 17, fontWeight: "900", color: "#041d4d" },
  studentMeta: { fontSize: 12.5, color: "#4e6785", marginTop: 2 },
  kpiRow: { flexDirection: "row", gap: 8 },
  kpiCard: {
    flex: 1,
    borderRadius: 14,
    paddingVertical: 12,
    paddingHorizontal: 8,
    alignItems: "center",
  },
  kpiValue: { color: "#ffffff", fontSize: 13.5, fontWeight: "900" },
  kpiLabel: { color: "rgba(255,255,255,0.9)", fontSize: 10.5, fontWeight: "700", marginTop: 3 },
  tabRow: { flexDirection: "row", gap: 8 },
  tabBtn: {
    flex: 1,
    backgroundColor: "#ffffff",
    borderRadius: 12,
    paddingVertical: 10,
    alignItems: "center",
    borderWidth: 1,
    borderColor: "#d7e4f5",
  },
  tabText: { fontSize: 13, fontWeight: "700", color: "#0b2e6b" },
  tabTextActive: { color: "#ffffff" },
  listRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
    paddingVertical: 11,
    borderBottomWidth: 1,
    borderBottomColor: "#edf2f9",
    gap: 8,
  },
  listRowMain: { flex: 1 },
  rowTitle: { fontSize: 13.5, fontWeight: "800", color: "#041d4d" },
  rowSub: { fontSize: 12, color: "#3d5675", marginTop: 2 },
  rowMeta: { fontSize: 11.5, color: "#607794", marginTop: 2 },
  badge: { paddingHorizontal: 9, paddingVertical: 5, borderRadius: 999 },
  badgeText: { fontSize: 10.5, fontWeight: "800" },
  receiptBtn: {
    borderWidth: 1.5,
    borderRadius: 999,
    paddingHorizontal: 11,
    paddingVertical: 6,
    backgroundColor: "#eef5ff",
  },
  receiptBtnText: { fontSize: 11.5, fontWeight: "800" },
  btnDisabled: { opacity: 0.6 },
  primaryBtn: { borderRadius: 999, paddingHorizontal: 22, paddingVertical: 12, alignItems: "center" },
  primaryBtnText: { color: "#ffffff", fontWeight: "800", fontSize: 14 },
  centerBox: { flex: 1, alignItems: "center", justifyContent: "center", padding: 24, gap: 12 },
  mutedText: { fontSize: 13, color: "#5f7694" },
  errorText: { fontSize: 13.5, color: "#d32f2f", fontWeight: "700", textAlign: "center" },
  invoiceRightCol: { alignItems: "flex-end", gap: 6 },
  paySmallBtn: {
    borderRadius: 999,
    paddingHorizontal: 12,
    paddingVertical: 5,
  },
  paySmallBtnText: { color: "#ffffff", fontSize: 11, fontWeight: "800" },
  payHeaderRow: {
    flexDirection: "row",
    alignItems: "center",
    justifyContent: "space-between",
  },
  cancelLink: { fontSize: 13, fontWeight: "800" },
  inputLabel: {
    fontSize: 12,
    fontWeight: "700",
    color: "#0b2e6b",
    marginTop: 10,
    marginBottom: 4,
  },
  input: {
    backgroundColor: "#f7faff",
    borderWidth: 1,
    borderColor: "#c8dcf4",
    borderRadius: 10,
    paddingHorizontal: 12,
    paddingVertical: 9,
    fontSize: 14,
    color: "#041d4d",
  },
  quickFillRow: { flexDirection: "row", gap: 8, marginTop: 8 },
  quickFillBtn: {
    backgroundColor: "#eef5ff",
    borderWidth: 1,
    borderColor: "#c8dcf4",
    borderRadius: 999,
    paddingHorizontal: 11,
    paddingVertical: 5,
  },
  quickFillText: { fontSize: 11.5, fontWeight: "700", color: "#0b2e6b" },
  methodRow: { flexDirection: "row", flexWrap: "wrap", gap: 6 },
  methodPill: {
    backgroundColor: "#ffffff",
    borderWidth: 1,
    borderColor: "#c8dcf4",
    borderRadius: 999,
    paddingHorizontal: 11,
    paddingVertical: 6,
  },
  methodPillText: { fontSize: 11.5, fontWeight: "700", color: "#0b2e6b" },
  methodPillTextActive: { color: "#ffffff" },
  errorBox: {
    backgroundColor: "#ffebee",
    borderRadius: 10,
    padding: 10,
    marginTop: 8,
  },
});
