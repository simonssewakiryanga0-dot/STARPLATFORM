import { Platform } from "react-native";
import * as FileSystem from "expo-file-system";
import * as SecureStore from "expo-secure-store";
import { enqueueMobileMutation, isMobileQueueEligible } from "../offline/offlineQueue";

/**
 * Shared TypeScript REST API Client for STAR PLATFORM React Native (Android & iOS).
 * Connects strictly to the centralized Spring Boot /api/v1 backend with JWT authentication
 * and SecureStore session persistence.
 */

export const API_BASE_URL: string = (
  process.env.EXPO_PUBLIC_STAR_API_URL ||
  (Platform.OS === "android"
    ? "http://10.0.2.2:8080/api/v1"
    : "http://localhost:8080/api/v1")
).replace(/\/+$/, "");

const SESSION_STORAGE_KEY = "star_platform_mobile_session_v1";

// ============================================================================
// Authentication & Role Types
// ============================================================================

export type MobileRole = "TEACHER" | "STUDENT" | "PARENT" | "UNSUPPORTED_ON_MOBILE";

export interface InstitutionSummary {
  id: string;
  code: string;
  name: string;
  type: string;
  motto?: string | null;
  district?: string | null;
  countryCode: string;
  logoKey?: string | null;
  email?: string | null;
  phoneNumber?: string | null;
  website?: string | null;
  shortName?: string | null;
  physicalAddress?: string | null;
  description?: string | null;
  primaryColor?: string | null;
  secondaryColor?: string | null;
  loginAccentColor?: string | null;
}

export interface AuthenticatedUser {
  id: string;
  firstName: string;
  lastName: string;
  username?: string | null;
  email: string | null;
  profileImageKey?: string | null;
  superAdmin: boolean;
  roles: string[];
  permissions: string[];
  institutionId: string | null;
  institution: InstitutionSummary | null;
}

export interface AuthResponseData {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  user: AuthenticatedUser;
}

interface ApiEnvelope<T> {
  success: boolean;
  message?: string;
  code?: string;
  errorCode?: string;
  data: T;
}

export interface InstitutionChoice {
  code: string;
  name: string;
  type?: string | null;
}

export class StarApiError extends Error {
  status: number;
  errorCode?: string;
  data?: unknown;

  constructor(message: string, status: number, errorCode?: string, data?: unknown) {
    super(message);
    this.name = "StarApiError";
    this.status = status;
    this.errorCode = errorCode;
    this.data = data;
  }
}

// ============================================================================
// Shared Academic / Library / Examination / Grading DTOs (matching backend)
// ============================================================================

export interface AcademicYearDto {
  id: string;
  yearName: string;
  startDate: string | null;
  endDate: string | null;
  status: string;
}

export interface AcademicPeriodDto {
  id: string;
  academicYearId: string;
  periodName: string;
  periodType: string;
  startDate: string | null;
  endDate: string | null;
  status: string;
}

export interface ExaminationDto {
  id: string;
  academicYearId: string;
  academicPeriodId: string;
  subjectId: string;
  academicUnitId: string | null;
  examinationName: string;
  examinationType: string | null;
  examinationMode: string;
  totalMarks: number;
  passMark: number | null;
  startAt: string | null;
  endAt: string | null;
  durationMinutes: number | null;
  venue: string | null;
  instructions: string | null;
  status: string;
  createdAt: string | null;
}

export interface AssessmentComponentDto {
  id: string;
  subjectId: string;
  academicPeriodId: string;
  componentName: string;
  weightingPercentage: number;
  maximumMarks: number;
}

export interface AssessmentResultDto {
  id: string;
  enrollmentId: string;
  assessmentComponentId: string;
  marksObtained: number;
  maximumMarks: number;
  remarks: string | null;
  status: string;
  enteredAt: string | null;
  approvedAt: string | null;
}

export interface ResourceDto {
  id: string;
  categoryId: string | null;
  title: string;
  author: string | null;
  isbn: string | null;
  publisher: string | null;
  publicationYear: number | null;
  resourceType: string;
  shelfLocation: string | null;
  totalCopies: number;
  availableCopies: number;
  status: string;
  uploadedAt: string | null;
}

// ============================================================================
// Teacher Portal DTOs (matching PortalDtos.TeacherPortalOverviewDto)
// ============================================================================

export interface TeacherDto {
  id: string;
  staffNumber: string;
  firstName: string;
  lastName: string;
  gender: string | null;
  dateOfBirth: string | null;
  email: string | null;
  phoneNumber: string | null;
  department: string | null;
  qualification: string | null;
  experienceYears: number | null;
  employmentType: string | null;
  specialization: string | null;
  employmentStatus: string;
  address: string | null;
  homeTown: string | null;
  nationality: string | null;
  nextOfKinName: string | null;
  nextOfKinPhone: string | null;
  bio: string | null;
  profileImageKey: string | null;
  joinedAt: string | null;
  createdAt: string | null;
  portalAccountLinked?: boolean;
}

export interface TeacherAssignmentItemDto {
  id: string;
  academicUnitId: string;
  unitCode: string;
  unitName: string;
  streamName: string | null;
  subjectId: string;
  subjectCode: string;
  subjectName: string;
  academicYearId: string;
  yearName: string;
  academicPeriodId: string | null;
  periodName: string | null;
  status: string;
  enrolledStudentCount: number;
  createdAt: string | null;
}

export interface TeacherRosterStudentDto {
  enrollmentId: string;
  studentId: string;
  academicUnitId: string;
  academicYearId: string;
  admissionNumber: string;
  firstName: string;
  lastName: string;
  rollNumber: string | null;
  studentStatus: string;
}

export type AttendanceSessionType =
  | "CLASS"
  | "SUBJECT"
  | "PRACTICAL"
  | "MORNING"
  | "AFTERNOON";

export type AttendanceStatus = "PRESENT" | "ABSENT" | "LATE" | "EXCUSED";

export interface TeacherAttendanceSessionItemDto {
  id: string;
  academicUnitId: string;
  unitLabel: string;
  academicPeriodId: string | null;
  subjectId: string | null;
  subjectLabel: string | null;
  sessionDate: string;
  sessionType: AttendanceSessionType | string;
  status: string;
  totalStudents: number;
  presentCount: number;
  absentCount: number;
  lateCount: number;
  excusedCount: number;
  attendancePercentage: number;
  createdAt: string | null;
}

export interface TeacherClassPerformanceItemDto {
  id: string;
  enrollmentId: string;
  studentId: string;
  studentName: string;
  admissionNumber: string;
  academicUnitId: string;
  unitLabel: string;
  subjectId: string;
  subjectCode: string;
  subjectName: string;
  academicPeriodId: string;
  periodName: string;
  totalScore: number;
  gradeLabel: string | null;
  gradePoints: number | null;
  remarks: string | null;
  passStatus: string | null;
  calculationVersion: number;
  status: string;
  calculatedAt: string | null;
}

export interface TeacherPortalOverviewDto {
  teacher: TeacherDto;
  assignments: TeacherAssignmentItemDto[];
  academicYears: AcademicYearDto[];
  academicPeriods: AcademicPeriodDto[];
  students: TeacherRosterStudentDto[];
  examinations: ExaminationDto[];
  assessmentComponents: AssessmentComponentDto[];
  assessmentResults: AssessmentResultDto[];
  attendanceSessions: TeacherAttendanceSessionItemDto[];
  classPerformance: TeacherClassPerformanceItemDto[];
}

export interface TeacherCreateAttendanceSessionRequest {
  academicUnitId: string;
  academicPeriodId?: string | null;
  subjectId?: string | null;
  sessionDate: string;
  sessionType?: AttendanceSessionType;
}

export interface AttendanceSessionDto {
  id: string;
  academicUnitId: string;
  academicPeriodId: string | null;
  subjectId: string | null;
  teacherId: string | null;
  sessionDate: string;
  sessionType: string;
  status: string;
  createdAt: string | null;
}

export interface StudentAttendanceEntry {
  studentId: string;
  status: AttendanceStatus;
  remarks?: string | null;
}

export interface SubmitAttendanceBatchRequest {
  entries: StudentAttendanceEntry[];
  markSessionCompleted: boolean;
}

export interface AttendanceRecordDto {
  id: string;
  sessionId: string;
  studentId: string;
  status: AttendanceStatus | string;
  remarks: string | null;
  recordedAt: string | null;
}

export interface AttendanceSummaryDto {
  sessionId: string;
  totalStudents: number;
  presentCount: number;
  absentCount: number;
  lateCount: number;
  excusedCount: number;
  attendancePercentage: number;
  records: AttendanceRecordDto[];
}

export interface EnterMarksRequest {
  enrollmentId: string;
  assessmentComponentId: string;
  examinationId?: string | null;
  marksObtained: number;
  remarks?: string | null;
}

// ============================================================================
// Student Portal DTOs (matching PortalDtos.StudentPortalOverviewDto)
// ============================================================================

export interface StudentDto {
  id: string;
  admissionNumber: string;
  firstName: string;
  middleName: string | null;
  lastName: string;
  dateOfBirth: string | null;
  gender: string | null;
  email: string | null;
  phoneNumber: string | null;
  address: string | null;
  guardianName: string | null;
  guardianPhone: string | null;
  guardianEmail: string | null;
  profileImageKey: string | null;
  admissionDate: string | null;
  status: string;
  notes: string | null;
  createdAt: string | null;
  portalAccountLinked?: boolean;
}

export interface StudentEnrollmentItemDto {
  id: string;
  academicYearId: string;
  yearName: string;
  yearStatus: string;
  academicUnitId: string;
  unitCode: string;
  unitName: string;
  streamName: string | null;
  rollNumber: string | null;
  enrollmentDate: string | null;
  enrollmentStatus: string;
}

export interface StudentResultItemDto {
  id: string;
  enrollmentId: string;
  subjectId: string;
  subjectCode: string;
  subjectName: string;
  academicPeriodId: string;
  periodName: string;
  academicYearId: string;
  yearName: string;
  className: string;
  totalScore: number;
  gradeLabel: string | null;
  gradePoints: number | null;
  remarks: string | null;
  passStatus: string | null;
  calculationVersion: number;
  status: string;
  calculatedAt: string | null;
}

export interface StudentAttendanceRecordItemDto {
  id: string;
  sessionId: string;
  sessionDate: string;
  sessionType: string;
  className: string | null;
  subjectName: string | null;
  status: AttendanceStatus | string;
  remarks: string | null;
  recordedAt: string | null;
}

export interface StudentAttendanceOverviewDto {
  totalSessions: number;
  presentCount: number;
  absentCount: number;
  lateCount: number;
  excusedCount: number;
  attendancePercentage: number;
  records: StudentAttendanceRecordItemDto[];
}

export interface StudentInvoiceItemDto {
  id: string;
  invoiceNumber: string;
  feeCategory: string;
  totalAmount: number;
  amountPaid: number;
  balance: number;
  currencyCode: string;
  dueDate: string | null;
  status: string;
  overdue: boolean;
  createdAt: string | null;
}

export interface StudentPaymentItemDto {
  id: string;
  invoiceId: string;
  invoiceNumber: string;
  feeCategory: string;
  receiptNumber: string;
  amountPaid: number;
  currencyCode: string;
  paymentMethod: string;
  paymentDate: string;
  notes: string | null;
  createdAt: string | null;
}

export interface StudentFinanceOverviewDto {
  totalBilled: number;
  totalPaid: number;
  totalBalance: number;
  currencyCode: string;
  invoices: StudentInvoiceItemDto[];
  payments: StudentPaymentItemDto[];
}

export interface StudentLibraryBorrowingItemDto {
  id: string;
  resourceId: string;
  resourceTitle: string;
  author: string | null;
  isbn: string | null;
  resourceType: string;
  shelfLocation: string | null;
  issueDate: string;
  dueDate: string;
  returnDate: string | null;
  returnCondition: string | null;
  fineAmount: number;
  status: string;
  overdue: boolean;
  overdueDays: number;
  notes: string | null;
}

export interface StudentLibraryOverviewDto {
  activeLoansCount: number;
  overdueLoansCount: number;
  totalFinesUgx: number;
  borrowings: StudentLibraryBorrowingItemDto[];
  catalog: ResourceDto[];
}

export interface StudentPortalOverviewDto {
  student: StudentDto;
  enrollments: StudentEnrollmentItemDto[];
  academicPeriods: AcademicPeriodDto[];
  results: StudentResultItemDto[];
  attendance: StudentAttendanceOverviewDto;
  finance: StudentFinanceOverviewDto;
  library: StudentLibraryOverviewDto;
}

// ============================================================================
// Parent Portal DTOs (matching ParentPortalDtos.ParentPortalOverviewDto)
// ============================================================================

export interface ParentLinkedStudentDto {
  student: StudentDto;
  relationship: string;
  primaryGuardian: boolean;
  activeClassName: string | null;
  academicYearName: string | null;
  rollNumber: string | null;
  totalBilled: number;
  totalPaid: number;
  totalBalance: number;
  currencyCode: string;
  invoices: StudentInvoiceItemDto[];
  payments: StudentPaymentItemDto[];
}

export interface ParentPortalOverviewDto {
  school: InstitutionSummary;
  parentName: string;
  parentEmail: string | null;
  totalBilled: number;
  totalPaid: number;
  totalBalance: number;
  currencyCode: string;
  children: ParentLinkedStudentDto[];
}

export type ParentPaymentMethod = "MOBILE_MONEY" | "BANK_TRANSFER" | "ONLINE" | "CASH";

export interface SubmitParentPaymentRequest {
  studentId: string;
  invoiceId: string;
  amount: number;
  paymentMethod: ParentPaymentMethod;
  providerReference?: string | null;
  idempotencyKey: string;
  notes?: string | null;
}

export interface ParentPaymentResultDto {
  paymentId: string;
  institutionId: string;
  studentId: string;
  invoiceId: string;
  parentUserId: string;
  invoiceNumber: string;
  receiptNumber: string;
  amountPaid: number;
  invoiceBalanceRemaining: number;
  invoiceStatus: string;
  currencyCode: string;
  paymentMethod: string;
  providerReference: string | null;
  paymentStatus: string;
  paymentDate: string;
  createdAt: string | null;
  idempotentReplay: boolean;
}

// ============================================================================
// SecureStore Session Persistence & Role Resolution
// ============================================================================

export async function saveSession(session: AuthResponseData): Promise<void> {
  const serialized = JSON.stringify(session);
  await SecureStore.setItemAsync(SESSION_STORAGE_KEY, serialized);
}

export async function loadSavedSession(): Promise<AuthResponseData | null> {
  try {
    const raw = await SecureStore.getItemAsync(SESSION_STORAGE_KEY);
    if (!raw) {
      return null;
    }
    const parsed = JSON.parse(raw) as AuthResponseData;
    if (!parsed?.accessToken || !parsed?.user) {
      return null;
    }
    return parsed;
  } catch {
    return null;
  }
}

export async function clearSavedSession(): Promise<void> {
  try {
    await SecureStore.deleteItemAsync(SESSION_STORAGE_KEY);
  } catch {
    // Ignore storage cleanup errors
  }
}

export async function getStoredAccessToken(): Promise<string | null> {
  const saved = await loadSavedSession();
  return saved?.accessToken ?? null;
}

export function resolveMobileRole(user: AuthenticatedUser | null | undefined): MobileRole {
  if (!user) {
    return "UNSUPPORTED_ON_MOBILE";
  }
  const normalized = (user.roles || []).map((r) => r.trim().toUpperCase());
  if (
    user.superAdmin ||
    normalized.includes("SUPER_ADMIN") ||
    normalized.includes("ROLE_SUPER_ADMIN") ||
    normalized.includes("SCHOOL_ADMIN") ||
    normalized.includes("ROLE_SCHOOL_ADMIN") ||
    normalized.includes("ACCOUNTANT") ||
    normalized.includes("ROLE_ACCOUNTANT")
  ) {
    return "UNSUPPORTED_ON_MOBILE";
  }
  if (
    normalized.includes("TEACHER") ||
    normalized.includes("ROLE_TEACHER") ||
    normalized.includes("LECTURER") ||
    normalized.includes("ROLE_LECTURER") ||
    normalized.includes("INSTRUCTOR") ||
    normalized.includes("ROLE_INSTRUCTOR")
  ) {
    return "TEACHER";
  }
  if (normalized.includes("PARENT") || normalized.includes("ROLE_PARENT")) {
    return "PARENT";
  }
  if (normalized.includes("STUDENT") || normalized.includes("ROLE_STUDENT")) {
    return "STUDENT";
  }
  return "UNSUPPORTED_ON_MOBILE";
}

// ============================================================================
// Internal Authenticated Fetch Helper
// ============================================================================

async function apiRequest<T>(
  path: string,
  options: {
    method?: "GET" | "POST" | "PATCH" | "PUT" | "DELETE";
    token?: string;
    body?: unknown;
  } = {}
): Promise<T> {
  const headers: Record<string, string> = {
    Accept: "application/json",
  };
  if (options.body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (options.token) {
    headers.Authorization = `Bearer ${options.token}`;
  }

  const method = options.method || "GET";
  let response: Response;
  try {
    response = await fetch(`${API_BASE_URL}${path}`, {
      method,
      headers,
      body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
    });
  } catch (networkErr) {
    if (
      (method === "POST" || method === "PUT" || method === "PATCH") &&
      isMobileQueueEligible(path, method)
    ) {
      const queued = await enqueueMobileMutation(path, method, options.body);
      if (queued) {
        return { offlineMutationId: queued.id, queuedOffline: true } as T;
      }
    }
    throw new StarApiError(
      "You appear to be offline. This action requires an active internet connection.",
      0,
      "OFFLINE_UNAVAILABLE",
      networkErr
    );
  }

  const text = await response.text();
  let json: ApiEnvelope<T> | null = null;
  if (text) {
    try {
      json = JSON.parse(text) as ApiEnvelope<T>;
    } catch {
      json = null;
    }
  }

  if (!response.ok || (json && json.success === false)) {
    const message = json?.message || `API request failed (${response.status})`;
    const errorCode = json?.errorCode || json?.code;
    throw new StarApiError(message, response.status, errorCode, json?.data);
  }

  return (json ? json.data : undefined) as T;
}

// ============================================================================
// Public API Functions
// ============================================================================

export async function mobileLogin(
  identifier: string,
  password: string,
  platform: "ANDROID" | "IOS" = Platform.OS === "ios" ? "IOS" : "ANDROID",
  institutionCode?: string | null
): Promise<AuthResponseData> {
  const body: Record<string, unknown> = {
    identifier,
    password,
    clientType: platform,
    deviceName: `STAR Mobile (${platform})`,
  };
  if (institutionCode) {
    body.institutionCode = institutionCode;
  }
  const data = await apiRequest<AuthResponseData>("/auth/login", {
    method: "POST",
    body,
  });
  await saveSession(data);
  return data;
}

export async function mobileLogout(accessToken?: string | null): Promise<void> {
  try {
    if (accessToken) {
      await apiRequest<void>("/auth/logout", {
        method: "POST",
        token: accessToken,
        body: {},
      });
    }
  } catch {
    // Best-effort server logout before clearing local secure storage
  } finally {
    await clearSavedSession();
  }
}

// Teacher Self-Service Portal (/api/v1/portal/teacher/me*)

export async function fetchTeacherPortalOverview(
  accessToken: string
): Promise<TeacherPortalOverviewDto> {
  return apiRequest<TeacherPortalOverviewDto>("/portal/teacher/me", {
    method: "GET",
    token: accessToken,
  });
}

export async function createTeacherAttendanceSession(
  accessToken: string,
  payload: TeacherCreateAttendanceSessionRequest
): Promise<AttendanceSessionDto> {
  return apiRequest<AttendanceSessionDto>("/portal/teacher/me/attendance/sessions", {
    method: "POST",
    token: accessToken,
    body: payload,
  });
}

export async function submitTeacherAttendanceRecords(
  accessToken: string,
  sessionId: string,
  payload: SubmitAttendanceBatchRequest
): Promise<AttendanceSummaryDto> {
  return apiRequest<AttendanceSummaryDto>(
    `/portal/teacher/me/attendance/sessions/${encodeURIComponent(sessionId)}/records`,
    {
      method: "POST",
      token: accessToken,
      body: payload,
    }
  );
}

export async function enterTeacherMarks(
  accessToken: string,
  payload: EnterMarksRequest
): Promise<AssessmentResultDto> {
  return apiRequest<AssessmentResultDto>("/portal/teacher/me/marks", {
    method: "POST",
    token: accessToken,
    body: payload,
  });
}

export async function changeOwnPassword(
  accessToken: string,
  currentPassword: string,
  newPassword: string
): Promise<void> {
  await apiRequest<unknown>("/auth/change-password", {
    method: "POST",
    token: accessToken,
    body: { currentPassword, newPassword },
  });
}

// Student Self-Service Portal (/api/v1/portal/student/me*)

export async function fetchStudentPortalOverview(
  accessToken: string
): Promise<StudentPortalOverviewDto> {
  return apiRequest<StudentPortalOverviewDto>("/portal/student/me", {
    method: "GET",
    token: accessToken,
  });
}

export function getStudentReportCardPdfUrl(
  enrollmentId?: string | null,
  academicPeriodId?: string | null
): string {
  const params: string[] = [];
  if (enrollmentId && enrollmentId.trim()) {
    params.push(`enrollmentId=${encodeURIComponent(enrollmentId.trim())}`);
  }
  if (academicPeriodId && academicPeriodId.trim()) {
    params.push(`academicPeriodId=${encodeURIComponent(academicPeriodId.trim())}`);
  }
  const query = params.length > 0 ? `?${params.join("&")}` : "";
  return `${API_BASE_URL}/portal/student/me/report-card/pdf${query}`;
}

export function getStudentPaymentReceiptPdfUrl(paymentId: string): string {
  return `${API_BASE_URL}/portal/student/me/finance/payments/${encodeURIComponent(paymentId)}/receipt/pdf`;
}

export interface SubmitStudentPaymentRequest {
  invoiceId: string;
  amount: number;
  paymentMethod: ParentPaymentMethod;
  payerPhone?: string | null;
  providerReference?: string | null;
  idempotencyKey: string;
  notes?: string | null;
}

export interface StudentPaymentResultDto {
  paymentId: string;
  institutionId: string;
  studentId: string;
  invoiceId: string;
  invoiceNumber: string;
  receiptNumber: string;
  amountPaid: number;
  invoiceBalanceRemaining: number;
  invoiceStatus: string;
  currencyCode: string;
  paymentMethod: string;
  payerRole: string;
  payerPhone: string | null;
  providerReference: string | null;
  paymentStatus: string;
  paymentDate: string;
  createdAt: string;
  idempotentReplay: boolean;
}

export async function submitStudentPayment(
  accessToken: string,
  payload: SubmitStudentPaymentRequest
): Promise<StudentPaymentResultDto> {
  return apiRequest<StudentPaymentResultDto>("/portal/student/me/payments", {
    method: "POST",
    token: accessToken,
    body: payload,
  });
}

export function getStudentOwnPhotoUrl(): string {
  return `${API_BASE_URL}/portal/student/me/photo`;
}

// Parent Self-Service Portal (/api/v1/portal/parent/me*)

export async function fetchParentPortalOverview(
  accessToken: string
): Promise<ParentPortalOverviewDto> {
  return apiRequest<ParentPortalOverviewDto>("/portal/parent/me", {
    method: "GET",
    token: accessToken,
  });
}

export function getSchoolLogoUrl(institutionId: string): string {
  return `${API_BASE_URL}/institutions/${encodeURIComponent(institutionId)}/media/logo`;
}

export function getParentStudentPhotoUrl(studentId: string): string {
  return `${API_BASE_URL}/portal/parent/me/students/${encodeURIComponent(studentId)}/photo`;
}

export function getParentPaymentReceiptPdfUrl(paymentId: string): string {
  return `${API_BASE_URL}/portal/parent/me/finance/payments/${encodeURIComponent(paymentId)}/receipt/pdf`;
}

export async function submitParentPayment(
  accessToken: string,
  payload: SubmitParentPaymentRequest
): Promise<ParentPaymentResultDto> {
  return apiRequest<ParentPaymentResultDto>("/portal/parent/me/payments", {
    method: "POST",
    token: accessToken,
    body: payload,
  });
}

export interface GatewayPaymentIntentDto {
  id: string;
  institutionId: string;
  paymentScope: "STUDENT_FEE" | "SUBSCRIPTION";
  payerRole: "SCHOOL_ADMIN" | "PARENT" | "STUDENT";
  studentId: string | null;
  invoiceId: string | null;
  subscriptionPlanId: string | null;
  billingPeriods: number;
  provider: "SANDBOX" | "FLUTTERWAVE";
  paymentMethod: string;
  txRef: string;
  amountUgx: number;
  currencyCode: string;
  payerPhone: string | null;
  subaccountId: string | null;
  platformFeePercent: number;
  status: "PENDING" | "COMPLETED" | "FAILED" | "CANCELLED" | "EXPIRED";
  checkoutUrl: string | null;
  providerTxId: string | null;
  providerFlwRef: string | null;
  failureReason: string | null;
  settledStudentPaymentId: string | null;
  settledSubscriptionPaymentId: string | null;
  instructions: string | null;
  idempotentReplay: boolean;
  webhookVerifiedAt: string | null;
  createdAt: string;
}

export async function initiateGatewayPayment(
  accessToken: string,
  payload: {
    paymentScope: "STUDENT_FEE" | "SUBSCRIPTION";
    studentId?: string | null;
    invoiceId?: string | null;
    planCode?: string | null;
    billingPeriods?: number;
    amount?: number | null;
    paymentMethod: string;
    payerPhone?: string | null;
    idempotencyKey: string;
    notes?: string | null;
  }
): Promise<GatewayPaymentIntentDto> {
  return apiRequest<GatewayPaymentIntentDto>("/payments/gateway/initiate", {
    method: "POST",
    token: accessToken,
    body: payload,
  });
}

export async function verifyGatewayPayment(
  accessToken: string,
  intentId: string
): Promise<GatewayPaymentIntentDto> {
  return apiRequest<GatewayPaymentIntentDto>(
    `/payments/gateway/intents/${encodeURIComponent(intentId)}/verify`,
    { method: "POST", token: accessToken }
  );
}

export async function confirmSandboxGatewayPayment(
  accessToken: string,
  intentId: string
): Promise<GatewayPaymentIntentDto> {
  return apiRequest<GatewayPaymentIntentDto>(
    `/payments/gateway/intents/${encodeURIComponent(intentId)}/sandbox-confirm`,
    { method: "POST", token: accessToken }
  );
}

export interface DownloadedPdf {
  uri: string;
  filename: string;
}

export async function downloadAuthenticatedPdf(
  url: string,
  accessToken: string,
  suggestedFilename: string
): Promise<DownloadedPdf> {
  const baseDir = FileSystem.documentDirectory || FileSystem.cacheDirectory;
  if (!baseDir) {
    throw new Error("Local file storage is unavailable on this device.");
  }

  const safeFilename =
    suggestedFilename.replace(/[^a-zA-Z0-9._-]/g, "_") || "star-document.pdf";
  const targetUri = `${baseDir}${safeFilename}`;

  const result = await FileSystem.downloadAsync(url, targetUri, {
    headers: {
      Authorization: `Bearer ${accessToken}`,
      Accept: "application/pdf, application/json",
    },
  });

  if (result.status < 200 || result.status >= 300) {
    let errorMessage = `PDF download failed (${result.status})`;
    try {
      const text = await FileSystem.readAsStringAsync(result.uri);
      if (text) {
        const parsed = JSON.parse(text) as { message?: string };
        if (parsed?.message) {
          errorMessage = parsed.message;
        }
      }
    } catch {
      // Fall back to HTTP status error
    } finally {
      await FileSystem.deleteAsync(result.uri, { idempotent: true }).catch(
        () => undefined
      );
    }
    throw new Error(errorMessage);
  }

  return { uri: result.uri, filename: safeFilename };
}

// ============================================================================
// User-to-Super-Admin Feedback API (/api/v1/feedback)
// ============================================================================

export type FeedbackCategory =
  | "SUGGESTION"
  | "BUG"
  | "FEATURE_REQUEST"
  | "COMPLAINT"
  | "PRAISE"
  | "OTHER";

export type FeedbackStatus =
  | "NEW"
  | "REVIEWED"
  | "PLANNED"
  | "RESOLVED"
  | "DISMISSED";

export interface FeedbackDto {
  id: string;
  referenceNumber: string;
  userId: string;
  institutionId?: string | null;
  senderName: string;
  senderEmail?: string | null;
  senderRole: string;
  institutionName?: string | null;
  category: FeedbackCategory;
  rating?: number | null;
  subject: string;
  message: string;
  sourceClient: "WEB" | "DESKTOP" | "MOBILE" | "API";
  pageUrlOrScreen?: string | null;
  status: FeedbackStatus;
  superAdminReply?: string | null;
  respondedAt?: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface SubmitFeedbackPayload {
  category: FeedbackCategory;
  rating?: number | null;
  subject: string;
  message: string;
  pageUrlOrScreen?: string;
}

export async function submitFeedback(
  accessToken: string,
  payload: SubmitFeedbackPayload
): Promise<FeedbackDto> {
  return apiRequest<FeedbackDto>("/feedback", {
    method: "POST",
    token: accessToken,
    body: {
      ...payload,
      sourceClient: "MOBILE",
    },
  });
}

export async function listMyFeedback(
  accessToken: string
): Promise<FeedbackDto[]> {
  return apiRequest<FeedbackDto[]>("/feedback/mine", {
    method: "GET",
    token: accessToken,
  });
}

// ============================================================================
// Google Gemini AI Assistant Proxy (/api/v1/ai/chat)
// ============================================================================

export interface AiChatMessage {
  role: "user" | "assistant";
  content: string;
}

export interface AiChatResponseDto {
  reply: string;
  model: string;
  fallback: boolean;
  timestamp: string;
}

export async function askStarAi(
  accessToken: string,
  message: string,
  history: AiChatMessage[] = []
): Promise<AiChatResponseDto> {
  return apiRequest<AiChatResponseDto>("/ai/chat", {
    method: "POST",
    token: accessToken,
    body: { message, history: history.slice(-12) },
  });
}
