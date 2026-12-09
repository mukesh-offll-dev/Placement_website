package com.gces.placementcell.service;

import com.gces.placementcell.entity.Job;
import com.gces.placementcell.entity.JobSelectionRound;
import com.gces.placementcell.repository.ApplicationRoundResultRepository;
import com.gces.placementcell.repository.JobApplicationRepository;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Rewrites a job's selection rounds to a wanted list and order while keeping the rows that stay,
 * so candidates' current round and round results survive renames, inserts and reordering.
 *
 * Round numbers are unique per job, so renumbering runs in three flushed steps: removed rounds are
 * deleted, kept rounds move to a temporary range (1000+), then every round takes its final number.
 */
@Component
@RequiredArgsConstructor
public class JobRoundSync {

    private static final int TEMP_OFFSET = 1000;

    private final EntityManager entityManager;
    private final JobApplicationRepository applicationRepository;
    private final ApplicationRoundResultRepository roundResultRepository;

    /** The job's rounds sorted by round number. */
    public static List<JobSelectionRound> ordered(Job job) {
        List<JobSelectionRound> rounds = new ArrayList<>(job.getSelectionRounds());
        rounds.sort(Comparator.comparing(JobSelectionRound::getRoundNumber));
        return rounds;
    }

    /**
     * Makes the job's rounds exactly {@code wanted}, in that order. Entries with an id must be rounds
     * of this job (kept); entries without one are added. Rounds left out are deleted: candidates in
     * them lose their current round (their stage text and timeline stay) and their results go.
     */
    public void apply(Job job, List<JobSelectionRound> wanted) {
        Set<Long> keepIds = new HashSet<>();
        for (JobSelectionRound round : wanted) {
            if (round.getId() != null) {
                keepIds.add(round.getId());
            }
        }
        List<JobSelectionRound> current = ordered(job);
        List<Long> removedIds = current.stream()
                .map(JobSelectionRound::getId)
                .filter(id -> id != null && !keepIds.contains(id))
                .toList();
        if (!removedIds.isEmpty()) {
            applicationRepository.clearCurrentRound(removedIds);
            roundResultRepository.deleteByRoundIds(removedIds);
            job.getSelectionRounds().removeIf(round -> round.getId() != null && removedIds.contains(round.getId()));
            entityManager.flush();
        }

        List<JobSelectionRound> kept = wanted.stream().filter(r -> r.getId() != null).toList();
        boolean numbersChange = false;
        for (int i = 0; i < wanted.size(); i++) {
            JobSelectionRound round = wanted.get(i);
            if (round.getId() != null && round.getRoundNumber() != i + 1) {
                numbersChange = true;
                break;
            }
        }
        if (numbersChange) {
            for (int i = 0; i < kept.size(); i++) {
                kept.get(i).setRoundNumber((short) (TEMP_OFFSET + i + 1));
            }
            entityManager.flush();
        }

        short number = 1;
        for (JobSelectionRound round : wanted) {
            round.setRoundNumber(number++);
            if (round.getId() == null) {
                job.addSelectionRound(round);
            }
        }
        entityManager.flush();
    }

    /**
     * Rounds named as in {@code names}, in that order. Existing rounds are matched by name (case and
     * surrounding spaces ignored) and kept with their id, mode, date and description.
     */
    public void applyNames(Job job, List<String> names) {
        List<JobSelectionRound> available = new ArrayList<>(ordered(job));
        List<JobSelectionRound> wanted = new ArrayList<>();
        for (String raw : names) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String name = raw.trim();
            JobSelectionRound match = available.stream()
                    .filter(r -> key(r.getRoundName()).equals(key(name)))
                    .findFirst()
                    .orElse(null);
            if (match != null) {
                available.remove(match);
                match.setRoundName(name);
                wanted.add(match);
            } else {
                wanted.add(JobSelectionRound.builder().roundName(name).roundNumber((short) 1).build());
            }
        }
        apply(job, wanted);
    }

    private static String key(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }
}
