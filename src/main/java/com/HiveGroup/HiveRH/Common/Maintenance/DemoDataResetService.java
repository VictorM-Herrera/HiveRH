package com.HiveGroup.HiveRH.Common.Maintenance;

import com.HiveGroup.HiveRH.Common.Utils.Enums.AccountStatus;
import com.HiveGroup.HiveRH.Common.Utils.Enums.EmployeeStatus;
import com.HiveGroup.HiveRH.Common.Utils.Enums.RolEnum;
import com.HiveGroup.HiveRH.Features.Account.AccountEntity;
import com.HiveGroup.HiveRH.Features.Account.AccountRepository;
import com.HiveGroup.HiveRH.Features.Branch.BranchEntity;
import com.HiveGroup.HiveRH.Features.Department.DepartmentEntity;
import com.HiveGroup.HiveRH.Features.Employee.EmployeeEntity;
import com.HiveGroup.HiveRH.Features.EmployeeAssignment.EmployeeAssignmentEntity;
import com.HiveGroup.HiveRH.Features.Position.PositionEntity;
import jakarta.persistence.EntityManager;
import jakarta.validation.Validator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.HiveGroup.HiveRH.Features.Account.AccountEntity.PRIMARY_ADMIN_EMAIL;
import static com.HiveGroup.HiveRH.Features.Account.AccountEntity.PRIMARY_ADMIN_USERNAME;

@Service
@ConditionalOnProperty(prefix = "hiverh.demo-reset", name = "enabled", havingValue = "true")
public class DemoDataResetService {
    // Delete children before their referenced rows. DELETE participates in the transaction.
    private static final List<String> TABLES = List.of(
            "refresh_token_session", "certificate", "work_request", "work_schedule",
            "payroll_detail", "payroll", "payroll_period", "payroll_concept",
            "vacation", "license", "employee_assignment", "employee", "position", "department", "branch"
    );

    private final JdbcTemplate jdbc;
    private final EntityManager entities;
    private final AccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    private final ObjectMapper json;
    private final Validator validator;
    private final Resource baselineResource;
    private final String adminPassword;
    private final String userPassword;
    private final ZoneId zone;

    public DemoDataResetService(JdbcTemplate jdbc, EntityManager entities, AccountRepository accounts,
                                PasswordEncoder passwordEncoder, ObjectMapper json, Validator validator,
                                @Value("${hiverh.demo-reset.baseline}") Resource baselineResource,
                                @Value("${hiverh.demo-reset.admin-password}") String adminPassword,
                                @Value("${hiverh.demo-reset.user-password}") String userPassword,
                                @Value("${hiverh.demo-reset.zone}") ZoneId zone) {
        validatePassword(adminPassword, "DEMO_RESET_ADMIN_PASSWORD");
        this.jdbc = jdbc;
        this.entities = entities;
        this.accounts = accounts;
        this.passwordEncoder = passwordEncoder;
        this.json = json;
        this.validator = validator;
        this.baselineResource = baselineResource;
        this.adminPassword = adminPassword;
        this.userPassword = userPassword;
        this.zone = zone;
    }

    @Transactional
    public void restoreBaseline() {
        DemoBaseline baseline = readBaseline();
        byte[] certificate = baseline.scenarios() == null ? null : readCertificate();
        LocalDateTime now = LocalDateTime.now(zone);
        String adminHash = passwordEncoder.encode(adminPassword);
        Map<String, String> employeeHashes = new HashMap<>();
        for (DemoBaseline.Person person : baseline.employees()) {
            String password = person.dni();
            if (person.usesDemoPassword()) {
                validatePassword(userPassword, "DEMO_RESET_USER_PASSWORD");
                if (userPassword.equals(person.dni())) {
                    throw new IllegalStateException("A ready-to-use demo user cannot use their DNI as password");
                }
                password = userPassword;
            }
            employeeHashes.put(person.dni(), passwordEncoder.encode(password));
        }

        TABLES.forEach(table -> jdbc.update("DELETE FROM `" + table + "`"));
        jdbc.update("DELETE FROM account WHERE LOWER(`user`) <> ?", PRIMARY_ADMIN_USERNAME);

        AccountEntity admin = accounts.findByUserIgnoreCase(PRIMARY_ADMIN_USERNAME).orElseGet(AccountEntity::new);
        admin.setUser(PRIMARY_ADMIN_USERNAME);
        admin.setEmail(PRIMARY_ADMIN_EMAIL);
        admin.setPassword(adminHash);
        admin.setRol(RolEnum.ADMIN);
        admin.setStatus(AccountStatus.ACTIVE);
        admin.setMustChangePassword(false);
        accounts.save(admin);

        Map<String, EmployeeEntity> employees = restoreOrganizationAndEmployees(baseline, employeeHashes);
        if (baseline.scenarios() != null) {
            new DemoScenarioSeeder(entities, now).restore(baseline.scenarios(), employees, certificate);
        }
    }

    private static void validatePassword(String password, String variableName) {
        if (password.isBlank() || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException(variableName + " must contain between 1 and 72 UTF-8 bytes");
        }
    }

    private byte[] readCertificate() {
        try (var input = new ClassPathResource("demo/certificate-sample.pdf").getInputStream()) {
            return input.readAllBytes();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read the bundled demo certificate", exception);
        }
    }

    private DemoBaseline readBaseline() {
        DemoBaseline baseline;
        try (var input = baselineResource.getInputStream()) {
            baseline = json.readValue(input, DemoBaseline.class);
        } catch (IOException | RuntimeException exception) {
            throw new IllegalStateException("Unable to read DEMO_RESET_BASELINE");
        }
        if (baseline == null || !validator.validate(baseline).isEmpty()) {
            throw new IllegalStateException("DEMO_RESET_BASELINE is incomplete or contains invalid fields");
        }
        Set<String> branches = requireUnique(baseline.branches().stream().map(DemoBaseline.Branch::name).toList());
        Set<String> departments = requireUnique(baseline.departments());
        Set<String> positions = requireUnique(baseline.positions());
        requireUnique(baseline.employees().stream().map(DemoBaseline.Person::dni).toList());

        for (DemoBaseline.Person person : baseline.employees()) {
            if (!branches.contains(person.branch()) || !departments.contains(person.department())
                    || !positions.contains(person.position())) {
                throw new IllegalStateException("A demo employee references an unknown branch, department or position");
            }
            if (person.role() == RolEnum.ADMIN || person.birthDate().plusYears(18).isAfter(person.hireDate())
                    || !Double.isFinite(person.baseSalary())) {
                throw new IllegalStateException("A demo employee has an invalid role, age at hire or salary");
            }
        }
        validateScenarios(baseline);
        return baseline;
    }

    private void validateScenarios(DemoBaseline baseline) {
        DemoBaseline.Scenarios scenarios = baseline.scenarios();
        if (scenarios == null) {
            return;
        }
        Set<String> exampleEmployees = requireUnique(List.of(scenarios.pendingVacationDni(),
                scenarios.licenseAndApprovedVacationDni(), scenarios.rejectedVacationDni()));
        for (String dni : exampleEmployees) {
            requirePersonWithRole(baseline, dni, RolEnum.EMPLOYEE);
        }
        DemoBaseline.Person reviewer = requirePersonWithRole(baseline, scenarios.reviewerDni(), RolEnum.STAFF);
        if (!reviewer.usesDemoPassword()) {
            throw new IllegalStateException("The demo scenario reviewer must be ready to use");
        }
    }

    private DemoBaseline.Person requirePersonWithRole(DemoBaseline baseline, String dni, RolEnum role) {
        return baseline.employees().stream()
                .filter(person -> person.dni().equals(dni) && person.role() == role)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Demo scenarios reference an unknown account for role " + role));
    }

    private Set<String> requireUnique(List<String> values) {
        Set<String> unique = new HashSet<>(values);
        if (unique.size() != values.size()) {
            throw new IllegalStateException("DEMO_RESET_BASELINE contains duplicate names or DNIs");
        }
        return unique;
    }

    private Map<String, EmployeeEntity> restoreOrganizationAndEmployees(DemoBaseline baseline,
                                                                        Map<String, String> employeeHashes) {
        Map<String, BranchEntity> branches = new HashMap<>();
        for (DemoBaseline.Branch branch : baseline.branches()) {
            BranchEntity entity = BranchEntity.builder()
                    .branchName(branch.name()).city(branch.city()).address(branch.address()).isActive(true)
                    .build();
            entities.persist(entity);
            branches.put(branch.name(), entity);
        }
        Map<String, DepartmentEntity> departments = new HashMap<>();
        for (String name : baseline.departments()) {
            DepartmentEntity department = DepartmentEntity.builder().departmentName(name).isActive(true).build();
            entities.persist(department);
            departments.put(name, department);
        }
        Map<String, PositionEntity> positions = new HashMap<>();
        for (String name : baseline.positions()) {
            PositionEntity position = PositionEntity.builder().positionName(name).isActive(true).build();
            entities.persist(position);
            positions.put(name, position);
        }
        Map<String, EmployeeEntity> employees = new HashMap<>();
        for (DemoBaseline.Person person : baseline.employees()) {
            EmployeeEntity employee = createEmployee(person, employeeHashes.get(person.dni()));
            employees.put(person.dni(), employee);
            EmployeeAssignmentEntity assignment = new EmployeeAssignmentEntity();
            assignment.setEmployee(employee);
            assignment.setBranch(branches.get(person.branch()));
            assignment.setDepartment(departments.get(person.department()));
            assignment.setPosition(positions.get(person.position()));
            assignment.setStartDate(person.hireDate());
            entities.persist(assignment);
        }
        return employees;
    }

    private EmployeeEntity createEmployee(DemoBaseline.Person person, String passwordHash) {
        AccountEntity account = AccountEntity.builder()
                .user(person.dni())
                .email(person.dni() + "@hiverh.com")
                .password(passwordHash)
                .rol(person.role())
                .status(AccountStatus.ACTIVE)
                .mustChangePassword(!person.usesDemoPassword())
                .build();
        entities.persist(account);

        EmployeeEntity employee = EmployeeEntity.builder()
                .dni(person.dni())
                .name(person.firstName())
                .lastName(person.lastName())
                .phoneNumber(person.phone())
                .genre(person.genre())
                .city(person.city())
                .address(person.address())
                .birthdate(person.birthDate())
                .hireDate(person.hireDate())
                .baseSalary(person.baseSalary())
                .status(EmployeeStatus.ACTIVE)
                .account(account)
                .build();
        entities.persist(employee);
        return employee;
    }
}
