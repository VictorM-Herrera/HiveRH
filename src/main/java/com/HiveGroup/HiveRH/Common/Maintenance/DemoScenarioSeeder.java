package com.HiveGroup.HiveRH.Common.Maintenance;

import com.HiveGroup.HiveRH.Common.Utils.Enums.AbsenceStatus;
import com.HiveGroup.HiveRH.Common.Utils.Enums.PayrollConceptType;
import com.HiveGroup.HiveRH.Common.Utils.Enums.PayrollStatus;
import com.HiveGroup.HiveRH.Common.Utils.Enums.WorkRequestType;
import com.HiveGroup.HiveRH.Common.Utils.Enums.WorkScheduleType;
import com.HiveGroup.HiveRH.Features.Account.AccountEntity;
import com.HiveGroup.HiveRH.Features.Certificate.CertificateEntity;
import com.HiveGroup.HiveRH.Features.Employee.EmployeeEntity;
import com.HiveGroup.HiveRH.Features.License.LicenseEntity;
import com.HiveGroup.HiveRH.Features.Payroll.PayrollEntity;
import com.HiveGroup.HiveRH.Features.PayrollConcept.PayrollConceptEntity;
import com.HiveGroup.HiveRH.Features.PayrollDetail.PayrollDetailEntity;
import com.HiveGroup.HiveRH.Features.PayrollPeriod.PayrollPeriodEntity;
import com.HiveGroup.HiveRH.Features.Vacation.VacationEntity;
import com.HiveGroup.HiveRH.Features.WorkRequest.WorkRequestEntity;
import com.HiveGroup.HiveRH.Features.WorkSchedule.WorkScheduleEntity;
import jakarta.persistence.EntityManager;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.Map;

final class DemoScenarioSeeder {
    private static final LocalTime SHIFT_START = LocalTime.of(9, 0);
    private static final LocalTime SHIFT_END = LocalTime.of(17, 0);

    private final EntityManager entities;
    private final LocalDateTime now;
    private final LocalDate today;
    private final LocalDate monday;

    DemoScenarioSeeder(EntityManager entities, LocalDateTime now) {
        this.entities = entities;
        this.now = now;
        this.today = now.toLocalDate();
        this.monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    void restore(DemoBaseline.Scenarios scenarios, Map<String, EmployeeEntity> employees, byte[] certificate) {
        EmployeeEntity pendingVacationEmployee = employees.get(scenarios.pendingVacationDni());
        EmployeeEntity licenseEmployee = employees.get(scenarios.licenseAndApprovedVacationDni());
        EmployeeEntity rejectedVacationEmployee = employees.get(scenarios.rejectedVacationDni());
        AccountEntity reviewer = employees.get(scenarios.reviewerDni()).getAccount();

        restoreVacations(pendingVacationEmployee, licenseEmployee, rejectedVacationEmployee, reviewer);
        restoreLicense(licenseEmployee, certificate);
        restoreScheduleAndRequest(pendingVacationEmployee, reviewer);
        restorePayrolls(pendingVacationEmployee, licenseEmployee);
    }

    private void restoreVacations(EmployeeEntity pending, EmployeeEntity approved, EmployeeEntity rejected,
                                  AccountEntity reviewer) {
        LocalDate futureStart = monday.plusWeeks(2);
        entities.persist(VacationEntity.builder()
                .employee(pending).status(AbsenceStatus.PENDING).requestDate(today)
                .startDate(futureStart).endDate(futureStart.plusDays(2)).build());

        LocalDate historyStart = monday.minusWeeks(2);
        LocalDate historyRequestDate = historyStart.minusWeeks(1);
        entities.persist(VacationEntity.builder()
                .employee(approved).status(AbsenceStatus.APPROVED).requestDate(historyRequestDate)
                .startDate(historyStart).endDate(historyStart.plusDays(4))
                .reviewedBy(reviewer).reviewComment("Aprobada. Cobertura confirmada.").build());
        entities.persist(VacationEntity.builder()
                .employee(rejected).status(AbsenceStatus.REJECTED).requestDate(historyRequestDate)
                .startDate(historyStart).endDate(historyStart.plusDays(1))
                .reviewedBy(reviewer).reviewComment("Sin cobertura para esas fechas.").build());
    }

    private void restoreLicense(EmployeeEntity employee, byte[] certificate) {
        LicenseEntity license = LicenseEntity.builder()
                .employee(employee)
                .requestDate(today)
                .startDate(today)
                .endDate(today.plusDays(1))
                .status(AbsenceStatus.PENDING)
                .motive("Consulta médica ficticia")
                .build();
        entities.persist(license);
        entities.persist(CertificateEntity.builder()
                .license(license).file(certificate).description("Certificado de muestra sin datos personales")
                .uploadDate(today).build());
    }

    private void restoreScheduleAndRequest(EmployeeEntity employee, AccountEntity reviewer) {
        LocalDate target = today.plusDays(1);
        if (target.getDayOfWeek() == DayOfWeek.SATURDAY || target.getDayOfWeek() == DayOfWeek.SUNDAY) {
            target = monday.plusWeeks(1);
        }
        for (int offset = 0; offset < 5; offset++) {
            persistSchedule(employee, reviewer, monday.plusDays(offset));
        }
        if (target.isAfter(monday.plusDays(4))) {
            persistSchedule(employee, reviewer, target);
        }
        entities.persist(WorkRequestEntity.builder()
                .employee(employee).requestType(WorkRequestType.SHIFT_CHANGE)
                .requestDate(today).targetDate(target)
                .startTime(SHIFT_START.plusHours(1)).endTime(SHIFT_END.plusHours(1))
                .reason("Mover el turno una hora para cubrir el cierre").build());
    }

    private void persistSchedule(EmployeeEntity employee, AccountEntity reviewer, LocalDate date) {
        entities.persist(WorkScheduleEntity.builder()
                .employee(employee).createdBy(reviewer).workDate(date).type(WorkScheduleType.WORKDAY)
                .startTime(SHIFT_START).endTime(SHIFT_END).note("Turno de muestra").build());
    }

    private void restorePayrolls(EmployeeEntity confirmedEmployee, EmployeeEntity draftEmployee) {
        YearMonth month = YearMonth.from(today).minusMonths(1);
        PayrollPeriodEntity period = PayrollPeriodEntity.builder()
                .year(month.getYear()).month(month.getMonthValue()).createdAt(now).build();
        entities.persist(period);
        PayrollConceptEntity bonus = PayrollConceptEntity.builder()
                .name("Bono de equipo").type(PayrollConceptType.ADDITION).build();
        PayrollConceptEntity deduction = PayrollConceptEntity.builder()
                .name("Adelanto de sueldo").type(PayrollConceptType.DEDUCTION).build();
        entities.persist(bonus);
        entities.persist(deduction);

        double bonusAmount = 25000.0;
        double deductionAmount = 5000.0;
        PayrollEntity confirmed = PayrollEntity.builder()
                .employee(confirmedEmployee).period(period).baseSalarySnapshot(confirmedEmployee.getBaseSalary())
                .status(PayrollStatus.CONFIRMED).createdAt(now).confirmedAt(now)
                .totalAdditions(bonusAmount).totalDeductions(deductionAmount).build();
        entities.persist(confirmed);
        entities.persist(PayrollDetailEntity.builder().payroll(confirmed).concept(bonus).amount(bonusAmount).build());
        entities.persist(PayrollDetailEntity.builder().payroll(confirmed).concept(deduction).amount(deductionAmount).build());

        entities.persist(PayrollEntity.builder()
                .employee(draftEmployee).period(period).baseSalarySnapshot(draftEmployee.getBaseSalary())
                .createdAt(now).build());
    }
}
