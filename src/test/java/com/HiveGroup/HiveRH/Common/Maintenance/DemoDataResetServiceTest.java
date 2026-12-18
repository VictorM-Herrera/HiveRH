package com.HiveGroup.HiveRH.Common.Maintenance;

import com.HiveGroup.HiveRH.Common.Utils.Enums.AccountStatus;
import com.HiveGroup.HiveRH.Common.Utils.Enums.RolEnum;
import com.HiveGroup.HiveRH.Features.Account.AccountEntity;
import com.HiveGroup.HiveRH.Features.Account.AccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = {
        "hiverh.demo-reset.enabled=true",
        "hiverh.demo-reset.cron=-",
        "hiverh.demo-reset.baseline=classpath:demo/baseline.example.json",
        "hiverh.demo-reset.admin-password=integration-test-password"
})
@ActiveProfiles("test")
class DemoDataResetServiceTest {
    @Autowired private DemoDataResetService resetService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private AccountRepository accounts;
    @Autowired private PasswordEncoder passwordEncoder;

    @Test
    void restoresBaselineAndRevertsChangesOnEveryReset() {
        resetService.restoreBaseline();
        Long adminId = accounts.findByUser("admin").orElseThrow().getId_account();
        jdbc.update("UPDATE account SET email = ?, password = ?, rol = ?, status = ?, must_change_password = true WHERE `user` = 'admin'",
                "edited@example.invalid", "changed", "STAFF", "INACTIVE");
        jdbc.update("INSERT INTO account (`user`, email, password, rol, status) VALUES (?, ?, ?, ?, ?)",
                "temporary", "temporary@example.invalid", "test", "EMPLOYEE", "ACTIVE");
        jdbc.update("UPDATE employee SET name = 'Editado', status = 'TERMINATED' WHERE dni = '99000001'");
        jdbc.update("UPDATE account SET password = 'changed', rol = 'ADMIN' WHERE `user` = '99000001'");
        jdbc.update("UPDATE branch SET name = 'Otra sucursal', active = false WHERE name = 'Central'");
        jdbc.update("UPDATE department SET name = 'Otro depto' WHERE name = 'Operaciones'");
        jdbc.update("UPDATE position SET active = false WHERE name = 'Auxiliar'");
        jdbc.update("UPDATE employee_assignment SET active = false, end_date = CURRENT_DATE");

        resetService.restoreBaseline();

        AccountEntity admin = accounts.findByUser("admin").orElseThrow();
        assertThat(admin.getId_account()).isEqualTo(adminId);
        assertThat(admin.getEmail()).isEqualTo("admin@hiverh.com");
        assertThat(admin.getRol()).isEqualTo(RolEnum.ADMIN);
        assertThat(admin.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(admin.getMustChangePassword()).isFalse();
        assertThat(passwordEncoder.matches("integration-test-password", admin.getPassword())).isTrue();
        assertThat(accounts.findByUser("temporary")).isEmpty();
        assertThat(accounts.findAll()).hasSize(6);
        assertThat(accounts.findAll().stream().filter(account -> account.getRol() == RolEnum.STAFF)).hasSize(2);
        AccountEntity employee = accounts.findByUser("99000001").orElseThrow();
        assertThat(employee.getRol()).isEqualTo(RolEnum.EMPLOYEE);
        assertThat(passwordEncoder.matches("99000001", employee.getPassword())).isTrue();
        assertThat(jdbc.queryForList("""
                SELECT e.name, b.name AS branch_name, d.name AS department_name, p.name AS position_name
                FROM employee e
                JOIN employee_assignment a ON a.id_employee = e.id_employee
                JOIN branch b ON b.id_branch = a.id_branch
                JOIN department d ON d.id_department = a.id_department
                JOIN position p ON p.id_position = a.id_position
                WHERE e.dni = '99000001' AND e.status = 'ACTIVE'
                  AND a.active = true AND a.end_date IS NULL AND b.active = true AND p.active = true
                """)).singleElement().satisfies(row ->
                assertThat(row.values()).containsExactly("Alex", "Central", "Operaciones", "Auxiliar"));
    }

    @Test
    void rollsBackDeletesWhenBaselineCannotBeInserted() {
        resetService.restoreBaseline();
        jdbc.update("UPDATE branch SET name = 'Demo editada' WHERE name = 'Central'");
        jdbc.execute("ALTER TABLE branch ADD CONSTRAINT reject_central CHECK (name <> 'Central')");
        try {
            assertThatThrownBy(resetService::restoreBaseline).hasStackTraceContaining("REJECT_CENTRAL");
            assertThat(accounts.count()).isEqualTo(6);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM branch WHERE name = 'Demo editada'", Long.class))
                    .isEqualTo(1L);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM employee_assignment", Long.class)).isEqualTo(5L);
        } finally {
            jdbc.execute("ALTER TABLE branch DROP CONSTRAINT reject_central");
        }
    }
}
