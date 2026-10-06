package com.brickroad.starcreator_webservice.generation;

import java.util.List;

/**
 * Result of validating one generated graph against a {@link GenerationConstraints}
 * (design D3 — best-effort: nothing here is an error). One {@link RequirementResult} per
 * {@link BodyRequirement}, in request order; {@link #allSatisfied()} is what the retry loop
 * checks and {@link #unsatisfiedLabels()} is what the envelope's {@code unsatisfied} array
 * carries.
 */
public record ValidationReport(List<RequirementResult> results) {

    public ValidationReport {
        results = List.copyOf(results);
    }

    /**
     * @param requirement the requirement that was checked
     * @param satisfied   whether some body of the target type met every constraint
     * @param boundBody   the first body that did, or {@code null}
     */
    public record RequirementResult(BodyRequirement requirement, boolean satisfied, BodyRef boundBody) {
    }

    public boolean allSatisfied() {
        return results.stream().allMatch(RequirementResult::satisfied);
    }

    public List<RequirementResult> unsatisfied() {
        return results.stream().filter(r -> !r.satisfied()).toList();
    }

    /** Labels of the unmet requirements, e.g. {@code ["Hot Jupiter + Ringed"]}. */
    public List<String> unsatisfiedLabels() {
        return unsatisfied().stream().map(r -> r.requirement().label()).toList();
    }

    public long satisfiedCount() {
        return results.stream().filter(RequirementResult::satisfied).count();
    }
}
