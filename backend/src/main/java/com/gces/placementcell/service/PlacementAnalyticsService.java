package com.gces.placementcell.service;

import com.gces.placementcell.entity.Job;
import com.gces.placementcell.entity.PlacementRecord;
import com.gces.placementcell.entity.enums.ApplicationStatus;
import com.gces.placementcell.entity.enums.PlacementRecordStatus;
import com.gces.placementcell.repository.JobApplicationRepository;
import com.gces.placementcell.repository.JobRepository;
import com.gces.placementcell.repository.PlacementRecordRepository;
import com.gces.placementcell.repository.StudentProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Placement statistics, computed from the permanent placement records (confirmed only) and, for
 * the recruitment funnel, from applications.
 *
 * Placement % = students with a confirmed record / students in scope. With an academic-year filter
 * the scope is that year's graduating batch (an academic year 2025-26 graduates batch "....-2026").
 * CTC figures are in LPA (lakhs per annum, CTC / 100000) over records that state a CTC.
 */
@Service
@RequiredArgsConstructor
public class PlacementAnalyticsService {

    private static final BigDecimal LAKH = BigDecimal.valueOf(100_000);

    /** CTC bands in LPA: [from, to). */
    private static final double[][] BANDS = {{0, 3}, {3, 5}, {5, 8}, {8, 12}, {12, 20}, {20, Double.MAX_VALUE}};
    private static final String[] BAND_LABELS = {"Below 3", "3 - 5", "5 - 8", "8 - 12", "12 - 20", "20+"};

    private final PlacementRecordRepository recordRepository;
    private final StudentProfileRepository studentProfileRepository;
    private final JobApplicationRepository applicationRepository;
    private final JobRepository jobRepository;

    public record Summary(long studentsInScope, long placedStudents, Double placementRate, long offers,
                          long multiOfferStudents, long companies, Double highestCtcLpa, Double averageCtcLpa,
                          Double medianCtcLpa) {
    }

    public record DepartmentStat(String department, long students, long placed, Double placementRate, long offers,
                                 Double averageCtcLpa, Double highestCtcLpa) {
    }

    public record CompanyStat(String company, long offers, long students, long departments,
                              Double averageCtcLpa, Double highestCtcLpa) {
    }

    public record YearStat(String academicYear, long students, long placed, Double placementRate, long offers,
                           long companies, Double averageCtcLpa, Double highestCtcLpa) {
    }

    public record Bucket(String label, long count) {
    }

    public record JobStat(Long jobId, String jobRole, String company, long applicants, long selected,
                          Double conversionRate) {
    }

    public record Analytics(Map<String, String> filters, Summary summary, List<DepartmentStat> departments,
                            List<CompanyStat> companies, List<YearStat> years, List<Bucket> ctcBands,
                            List<Bucket> monthly, List<Bucket> funnel, List<JobStat> topJobs) {
    }

    private record StudentRow(Long id, String department, String batch) {
    }

    @Transactional(readOnly = true)
    public Analytics analytics(String academicYear, String department, String batch) {
        String year = blank(academicYear) ? null : academicYear.trim();
        String dept = blank(department) ? null : department.trim().toUpperCase(Locale.ROOT);
        String bat = blank(batch) ? null : batch.trim();

        List<PlacementRecord> confirmed = recordRepository.findAll().stream()
                .filter(r -> r.getStatus() == PlacementRecordStatus.CONFIRMED)
                .toList();
        List<StudentRow> students = studentProfileRepository.findAnalyticsRows().stream()
                .map(row -> new StudentRow((Long) row[0], upper((String) row[1]), (String) row[2]))
                .toList();

        Predicate<PlacementRecord> recordDeptBatch = r -> (dept == null || dept.equals(upper(r.getDepartmentCode())))
                && (bat == null || bat.equals(r.getBatch()));
        Predicate<StudentRow> studentDeptBatch = s -> (dept == null || dept.equals(s.department()))
                && (bat == null || bat.equals(s.batch()));

        List<PlacementRecord> records = confirmed.stream()
                .filter(recordDeptBatch)
                .filter(r -> year == null || year.equals(r.getAcademicYear()))
                .toList();
        List<StudentRow> scope = students.stream()
                .filter(studentDeptBatch)
                .filter(s -> year == null || bat != null || graduatesIn(s.batch(), year))
                .toList();

        // -- Summary
        Set<Long> scopeIds = ids(scope);
        Set<Long> placedInScope = placedAmong(records, scopeIds);
        Map<String, Long> offersPerStudent = new HashMap<>();
        records.forEach(r -> offersPerStudent.merge(studentKey(r), 1L, Long::sum));
        List<Double> ctcs = ctcs(records);
        Summary summary = new Summary(scope.size(), offersPerStudent.size(),
                rate(placedInScope.size(), scope.size()), records.size(),
                offersPerStudent.values().stream().filter(n -> n > 1).count(),
                records.stream().map(r -> r.getCompanyName().toLowerCase(Locale.ROOT)).distinct().count(),
                max(ctcs), avg(ctcs), median(ctcs));

        // -- Departments
        Map<String, List<PlacementRecord>> recordsByDept = new TreeMap<>();
        records.forEach(r -> recordsByDept.computeIfAbsent(orUnknown(upper(r.getDepartmentCode())), k -> new ArrayList<>()).add(r));
        Map<String, List<StudentRow>> studentsByDept = new TreeMap<>();
        scope.forEach(s -> studentsByDept.computeIfAbsent(orUnknown(s.department()), k -> new ArrayList<>()).add(s));
        Set<String> deptKeys = new java.util.TreeSet<>(studentsByDept.keySet());
        deptKeys.addAll(recordsByDept.keySet());
        List<DepartmentStat> departments = new ArrayList<>();
        for (String key : deptKeys) {
            List<PlacementRecord> rs = recordsByDept.getOrDefault(key, List.of());
            List<StudentRow> ss = studentsByDept.getOrDefault(key, List.of());
            List<Double> c = ctcs(rs);
            departments.add(new DepartmentStat(key, ss.size(), placedAmong(rs, ids(ss)).size(),
                    rate(placedAmong(rs, ids(ss)).size(), ss.size()), rs.size(), avg(c), max(c)));
        }

        // -- Companies
        Map<String, List<PlacementRecord>> byCompany = new HashMap<>();
        records.forEach(r -> byCompany.computeIfAbsent(r.getCompanyName().trim(), k -> new ArrayList<>()).add(r));
        List<CompanyStat> companies = byCompany.entrySet().stream()
                .map(e -> {
                    List<Double> c = ctcs(e.getValue());
                    return new CompanyStat(e.getKey(), e.getValue().size(),
                            e.getValue().stream().map(PlacementAnalyticsService::studentKey).distinct().count(),
                            e.getValue().stream().map(r -> orUnknown(upper(r.getDepartmentCode()))).distinct().count(),
                            avg(c), max(c));
                })
                .sorted(Comparator.comparingLong(CompanyStat::offers).reversed()
                        .thenComparing(CompanyStat::company, String.CASE_INSENSITIVE_ORDER))
                .toList();

        // -- Academic years (department / batch filters apply, the year filter does not)
        Map<String, List<PlacementRecord>> byYear = new TreeMap<>();
        confirmed.stream().filter(recordDeptBatch)
                .forEach(r -> byYear.computeIfAbsent(r.getAcademicYear(), k -> new ArrayList<>()).add(r));
        if (year != null) {
            byYear.putIfAbsent(year, new ArrayList<>());
        }
        List<YearStat> years = new ArrayList<>();
        for (Map.Entry<String, List<PlacementRecord>> e : byYear.entrySet()) {
            List<StudentRow> cohort = students.stream().filter(studentDeptBatch)
                    .filter(s -> bat != null || graduatesIn(s.batch(), e.getKey())).toList();
            List<Double> c = ctcs(e.getValue());
            int placed = placedAmong(e.getValue(), ids(cohort)).size();
            years.add(new YearStat(e.getKey(), cohort.size(), placed, rate(placed, cohort.size()),
                    e.getValue().size(),
                    e.getValue().stream().map(r -> r.getCompanyName().toLowerCase(Locale.ROOT)).distinct().count(),
                    avg(c), max(c)));
        }

        // -- CTC bands
        long[] bandCounts = new long[BANDS.length];
        long undisclosed = 0;
        for (PlacementRecord r : records) {
            Double lpa = lpa(r.getCtcValue());
            if (lpa == null) {
                undisclosed++;
                continue;
            }
            for (int i = 0; i < BANDS.length; i++) {
                if (lpa >= BANDS[i][0] && lpa < BANDS[i][1]) {
                    bandCounts[i]++;
                    break;
                }
            }
        }
        List<Bucket> ctcBands = new ArrayList<>();
        for (int i = 0; i < BANDS.length; i++) {
            ctcBands.add(new Bucket(BAND_LABELS[i], bandCounts[i]));
        }
        ctcBands.add(new Bucket("Not disclosed", undisclosed));

        // -- Monthly offers
        Map<YearMonth, Long> months = new TreeMap<>();
        records.forEach(r -> months.merge(YearMonth.from(r.getPlacementDate()), 1L, Long::sum));
        if (year != null && PlacementRecordService.startYearOf(year) != null) {
            int start = PlacementRecordService.startYearOf(year);
            for (int m = 0; m < 12; m++) {
                YearMonth ym = YearMonth.of(start, 6).plusMonths(m);
                if (!ym.isAfter(YearMonth.now())) {
                    months.putIfAbsent(ym, 0L);
                }
            }
        }
        List<Bucket> monthly = months.entrySet().stream()
                .map(e -> new Bucket(e.getKey().toString(), e.getValue()))
                .toList();

        // -- Recruitment funnel and job performance (applications)
        Map<ApplicationStatus, Long> statusTotals = new EnumMap<>(ApplicationStatus.class);
        Map<Long, long[]> perJob = new HashMap<>();
        for (Object[] row : applicationRepository.countForAnalytics()) {
            Long jobId = (Long) row[0];
            LocalDate posted = (LocalDate) row[1];
            ApplicationStatus status = (ApplicationStatus) row[2];
            String d = upper((String) row[3]);
            String b = (String) row[4];
            long n = ((Number) row[5]).longValue();
            if (year != null && (posted == null || !year.equals(PlacementRecordService.academicYearOf(posted)))) {
                continue;
            }
            if ((dept != null && !dept.equals(d)) || (bat != null && !bat.equals(b))) {
                continue;
            }
            statusTotals.merge(status, n, Long::sum);
            long[] jobCounts = perJob.computeIfAbsent(jobId, k -> new long[2]);
            jobCounts[0] += n;
            if (status == ApplicationStatus.SELECTED) {
                jobCounts[1] += n;
            }
        }
        long applied = statusTotals.values().stream().mapToLong(Long::longValue).sum();
        long withdrawn = statusTotals.getOrDefault(ApplicationStatus.WITHDRAWN, 0L);
        long selected = statusTotals.getOrDefault(ApplicationStatus.SELECTED, 0L);
        long interviewed = statusTotals.getOrDefault(ApplicationStatus.INTERVIEW, 0L) + selected;
        long shortlisted = statusTotals.getOrDefault(ApplicationStatus.SHORTLISTED, 0L) + interviewed;
        List<Bucket> funnel = List.of(
                new Bucket("Applied", applied),
                new Bucket("Shortlisted", shortlisted),
                new Bucket("In rounds", interviewed),
                new Bucket("Selected", selected),
                new Bucket("Rejected", statusTotals.getOrDefault(ApplicationStatus.REJECTED, 0L)),
                new Bucket("Withdrawn", withdrawn));

        Map<Long, Job> jobs = new HashMap<>();
        if (!perJob.isEmpty()) {
            jobRepository.findAllForRecruitmentBoard().stream()
                    .filter(j -> perJob.containsKey(j.getId()))
                    .forEach(j -> jobs.put(j.getId(), j));
        }
        List<JobStat> topJobs = perJob.entrySet().stream()
                .filter(e -> jobs.containsKey(e.getKey()))
                .map(e -> {
                    Job j = jobs.get(e.getKey());
                    return new JobStat(j.getId(), j.getJobRole(),
                            j.getCompany() == null ? null : j.getCompany().getName(),
                            e.getValue()[0], e.getValue()[1], rate(e.getValue()[1], e.getValue()[0]));
                })
                .sorted(Comparator.comparingLong(JobStat::selected).reversed()
                        .thenComparing(Comparator.comparingLong(JobStat::applicants).reversed()))
                .limit(10)
                .toList();

        Map<String, String> filters = new LinkedHashMap<>();
        filters.put("academicYear", year);
        filters.put("department", dept);
        filters.put("batch", bat);
        return new Analytics(filters, summary, departments, companies, years, ctcBands, monthly, funnel, topJobs);
    }

    // ------------------------------------------------------------------ helpers

    /** Batch "2022-2026" graduates in academic year "2025-26". */
    static boolean graduatesIn(String batch, String academicYear) {
        Integer start = PlacementRecordService.startYearOf(academicYear);
        return start != null && batch != null && batch.trim().endsWith(String.valueOf(start + 1));
    }

    private static Set<Long> ids(List<StudentRow> rows) {
        Set<Long> set = new HashSet<>();
        rows.forEach(r -> set.add(r.id()));
        return set;
    }

    private static Set<Long> placedAmong(List<PlacementRecord> records, Set<Long> studentIds) {
        Set<Long> placed = new HashSet<>();
        for (PlacementRecord r : records) {
            Long id = r.getStudent() == null ? null : r.getStudent().getId();
            if (id != null && studentIds.contains(id)) {
                placed.add(id);
            }
        }
        return placed;
    }

    private static String studentKey(PlacementRecord r) {
        return r.getStudent() != null ? "id:" + r.getStudent().getId() : "reg:" + r.getRegisterNumber();
    }

    private static List<Double> ctcs(List<PlacementRecord> records) {
        return records.stream().map(r -> lpa(r.getCtcValue())).filter(Objects::nonNull).sorted().toList();
    }

    private static Double lpa(BigDecimal ctc) {
        if (ctc == null || ctc.signum() <= 0) {
            return null;
        }
        return ctc.divide(LAKH, 2, RoundingMode.HALF_UP).doubleValue();
    }

    private static Double rate(long part, long whole) {
        return whole == 0 ? null : round1(part * 100.0 / whole);
    }

    private static Double max(List<Double> sorted) {
        return sorted.isEmpty() ? null : sorted.get(sorted.size() - 1);
    }

    private static Double avg(List<Double> values) {
        return values.isEmpty() ? null : round2(values.stream().mapToDouble(Double::doubleValue).average().orElse(0));
    }

    private static Double median(List<Double> sorted) {
        if (sorted.isEmpty()) {
            return null;
        }
        int n = sorted.size();
        return round2(n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2);
    }

    private static Double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }

    private static Double round2(double v) {
        return Math.round(v * 100) / 100.0;
    }

    private static String upper(String v) {
        return v == null || v.isBlank() ? null : v.trim().toUpperCase(Locale.ROOT);
    }

    private static String orUnknown(String v) {
        return v == null ? "Unassigned" : v;
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank();
    }
}
