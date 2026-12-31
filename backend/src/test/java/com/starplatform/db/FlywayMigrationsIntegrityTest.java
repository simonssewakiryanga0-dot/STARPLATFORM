package com.starplatform.db;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FlywayMigrationsIntegrityTest {

    @Test
    void phaseOneFoundationMigrationsExistAndDefineCoreTables() throws Exception {
        List<String> expectedMigrations = List.of(
                "db/migration/V1__create_identity_tables.sql",
                "db/migration/V2__create_institution_tables.sql",
                "db/migration/V3__create_authorization_tables.sql",
                "db/migration/V4__enable_phase2_row_level_security.sql",
                "db/migration/V5__create_subscription_and_audit_tables.sql",
                "db/migration/V6__create_academic_tables.sql",
                "db/migration/V7__create_student_and_teacher_tables.sql",
                "db/migration/V8__create_attendance_tables.sql",
                "db/migration/V9__create_examination_tables.sql",
                "db/migration/V10__create_grading_tables.sql",
                "db/migration/V11__create_reporting_tables.sql",
                "db/migration/V12__create_finance_tables.sql",
                "db/migration/V13__create_library_tables.sql",
                "db/migration/V14__create_notifications_and_support_tables.sql",
                "db/migration/V15__create_sync_tables.sql",
                "db/migration/V16__add_school_identity_and_branding_columns.sql",
                "db/migration/V17__create_parent_role_and_student_links.sql",
                "db/migration/V18__add_parent_payment_tracking_and_idempotency.sql",
                "db/migration/V19__subscription_billing_and_student_payments.sql",
                "db/migration/V20__payment_gateway_and_school_subaccounts.sql",
                "db/migration/V21__create_user_feedback_table.sql",
                "db/migration/V22__add_feedback_page_url_or_screen.sql"
        );

        for (String path : expectedMigrations) {
            ClassPathResource resource = new ClassPathResource(path);
            assertThat(resource.exists())
                    .as("Migration %s must exist on classpath", path)
                    .isTrue();

            String sql = resource.getContentAsString(StandardCharsets.UTF_8);
            assertThat(sql).isNotBlank();
        }

        String v1 = new ClassPathResource("db/migration/V1__create_identity_tables.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v1).contains("users", "user_sessions", "password_reset_tokens");

        String v2 = new ClassPathResource("db/migration/V2__create_institution_tables.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v2).contains("institutions", "institution_photos", "institution_settings", "institution_memberships");

        String v3 = new ClassPathResource("db/migration/V3__create_authorization_tables.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v3).contains("roles", "permissions", "role_permissions", "platform_user_roles", "membership_roles", "SUPER_ADMIN", "SCHOOL_ADMIN");

        String v4 = new ClassPathResource("db/migration/V4__enable_phase2_row_level_security.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v4).contains("ENABLE ROW LEVEL SECURITY", "FORCE ROW LEVEL SECURITY", "app_current_institution_id");

        String v16 = new ClassPathResource("db/migration/V16__add_school_identity_and_branding_columns.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v16).contains("short_name", "primary_color", "secondary_color", "login_accent_color");

        String v17 = new ClassPathResource("db/migration/V17__create_parent_role_and_student_links.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v17).contains("PARENT", "parent_student_links", "ENABLE ROW LEVEL SECURITY", "FORCE ROW LEVEL SECURITY");

        String v18 = new ClassPathResource("db/migration/V18__add_parent_payment_tracking_and_idempotency.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v18).contains("parent_user_id", "provider_reference", "payment_status", "idempotency_key", "uq_student_payments_inst_idempotency");

        String v19 = new ClassPathResource("db/migration/V19__subscription_billing_and_student_payments.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v19).contains("subscription_payments", "ENABLE ROW LEVEL SECURITY", "FORCE ROW LEVEL SECURITY", "payer_role", "payer_phone");

        String v20 = new ClassPathResource("db/migration/V20__payment_gateway_and_school_subaccounts.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v20).contains("flutterwave_subaccount_id", "gateway_payment_intents", "payment_webhook_events", "FORCE ROW LEVEL SECURITY");

        String v21 = new ClassPathResource("db/migration/V21__create_user_feedback_table.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v21).contains("user_feedback", "super_admin_reply", "source_client", "ENABLE ROW LEVEL SECURITY", "FORCE ROW LEVEL SECURITY");

        String v22 = new ClassPathResource("db/migration/V22__add_feedback_page_url_or_screen.sql")
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(v22).contains("user_feedback", "page_url_or_screen");
    }
}
