/**
 * Shared TypeScript REST API Client for STAR PLATFORM React Native (Android & iOS).
 * Connects strictly to the same Spring Boot /api/v1 backend as the Web and JavaFX clients.
 */
export interface InstitutionSummary {
  id: string;
  code: string;
  name: string;
  type: string;
  motto?: string;
  district?: string;
  countryCode: string;
  logoKey?: string;
}

export interface AuthResponseData {
  accessToken: string;
  refreshToken: string;
  tokenType: string;
  expiresIn: number;
  user: {
    id: string;
    firstName: string;
    lastName: string;
    email: string;
    superAdmin: boolean;
    roles: string[];
    permissions: string[];
    institutionId: string | null;
    institution: InstitutionSummary | null;
  };
}

const API_BASE_URL = process.env.EXPO_PUBLIC_STAR_API_URL || "http://10.0.2.2:8080/api/v1";

export async function mobileLogin(
  identifier: string,
  password: string,
  platform: "ANDROID" | "IOS" = "ANDROID"
): Promise<AuthResponseData> {
  const response = await fetch(`${API_BASE_URL}/auth/login`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Accept: "application/json",
    },
    body: JSON.stringify({
      identifier,
      password,
      clientType: platform,
      deviceName: `STAR Mobile (${platform})`,
    }),
  });

  const json = await response.json();
  if (!response.ok || !json.success) {
    throw new Error(json.message || "Unable to sign in");
  }
  return json.data;
}
