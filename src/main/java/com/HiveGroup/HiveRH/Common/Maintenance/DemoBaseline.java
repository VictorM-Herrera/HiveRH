package com.HiveGroup.HiveRH.Common.Maintenance;

import com.HiveGroup.HiveRH.Common.Utils.Enums.GenreEnum;
import com.HiveGroup.HiveRH.Common.Utils.Enums.RolEnum;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

record DemoBaseline(
        @NotEmpty List<@NotNull @Valid Branch> branches,
        @NotEmpty List<@NotBlank @Size(max = 100) String> departments,
        @NotEmpty List<@NotBlank @Size(max = 100) String> positions,
        @NotEmpty List<@NotNull @Valid Person> employees,
        @Valid Scenarios scenarios
) {
    record Branch(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 100) String city,
            @NotBlank @Size(max = 100) String address
    ) {}

    record Person(
            @NotNull @Pattern(regexp = "[0-9]{7,8}") String dni,
            @NotBlank @Size(max = 100) String firstName,
            @NotBlank @Size(max = 100) String lastName,
            @NotBlank @Size(max = 100) String phone,
            @NotNull GenreEnum genre,
            @NotBlank @Size(max = 100) String city,
            @NotBlank @Size(max = 100) String address,
            @NotNull @Past LocalDate birthDate,
            @NotNull @PastOrPresent LocalDate hireDate,
            @NotNull @Positive Double baseSalary,
            @NotNull RolEnum role,
            @NotBlank String branch,
            @NotBlank String department,
            @NotBlank String position,
            Boolean readyToUse
    ) {
        boolean usesDemoPassword() {
            return Boolean.TRUE.equals(readyToUse);
        }
    }

    record Scenarios(
            @NotBlank String pendingVacationDni,
            @NotBlank String licenseAndApprovedVacationDni,
            @NotBlank String rejectedVacationDni,
            @NotBlank String reviewerDni
    ) {}
}
