package eu.ai4work.sws.service;

import eu.ai4work.sws.model.SlidingDecisionExplanation;
import eu.ai4work.sws.exception.InvalidInputParameterException;
import eu.ai4work.sws.model.VariableExplanation;
import eu.ai4work.sws.model.RuleExplanation;
import eu.ai4work.sws.model.SlidingDecision;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.sourceforge.jFuzzyLogic.FIS;
import net.sourceforge.jFuzzyLogic.FunctionBlock;
import net.sourceforge.jFuzzyLogic.defuzzifier.DefuzzifierDiscrete;
import net.sourceforge.jFuzzyLogic.membership.MembershipFunction;
import net.sourceforge.jFuzzyLogic.membership.MembershipFunctionDiscrete;
import net.sourceforge.jFuzzyLogic.rule.Variable;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RuleEngineService {
    private final FIS fuzzyInferenceSystem;
    private final List<String> requiredFuzzyInputParameters;
    private final List<String> outputVariableNamesFromFIS;

    /**
     * Evaluates the fuzzy inference rules based on the provided inputs, and it returns the sliding decision with its explanation.
     *
     * @param slidingDecisionInputParameters The input parameters from the sliding decision request.
     * @return SlidingDecision containing the result and the explanation of the sliding decision.
     */
    public SlidingDecision applySlidingDecisionRules(Map<String, Object> slidingDecisionInputParameters) {

        verifySlidingDecisionInputParameters(slidingDecisionInputParameters);

        setInputParametersToFuzzyInferenceSystem(slidingDecisionInputParameters);

        fuzzyInferenceSystem.evaluate();

        Map<String, String> decisionResultsForAllOutputParameters = readAllSlidingDecisionResultsFromFIS();

        SlidingDecisionExplanation decisionExplanation = readSlidingDecisionExplanationFromFuzzyInferenceSystem();

        return new SlidingDecision(decisionResultsForAllOutputParameters, decisionExplanation);
    }

    /**
     * Checks if any required sliding decision input parameters are unknown or missing.
     *
     * @param slidingDecisionInputParameters The input parameters from the sliding decision request.
     * @throws InvalidInputParameterException if one or more input parameters are unknown or missing.
     */
    private void verifySlidingDecisionInputParameters(Map<String, Object> slidingDecisionInputParameters)
            throws InvalidInputParameterException {
        Set<String> providedParameters = slidingDecisionInputParameters.keySet();

        // detect provided input parameters that are not required
        List<String> unknownParameters = providedParameters.stream()
                .filter(providedParameter -> !requiredFuzzyInputParameters.contains(providedParameter))
                .toList();

        // detect required parameters that are missing in the provided input
        List<String> missingParameters = requiredFuzzyInputParameters.stream()
                .filter(requiredParameter -> !providedParameters.contains(requiredParameter))
                .toList();

        if (!(unknownParameters.isEmpty() && missingParameters.isEmpty())) {
            String exceptionMessage = "Invalid sliding decision input.";
            if (!unknownParameters.isEmpty()) {
                exceptionMessage += " - Unknown parameter(s): " + unknownParameters;
            }
            if (!missingParameters.isEmpty()) {
                exceptionMessage += " - Missing parameter(s): " + missingParameters;
            }
            throw new InvalidInputParameterException(exceptionMessage);
        }
    }

    /**
     * Reads all sliding decision results to their corresponding linguistic terms from the fuzzy inference system.
     *
     * @return Map of sliding decision results which contains output variable names and
     * maps them to their result as a linguistic term.
     */
    private Map<String, String> readAllSlidingDecisionResultsFromFIS() {
        Map<String, String> resultsByOutputVariable = new HashMap<>();
        for (String outputVariableNameFromFIS : outputVariableNamesFromFIS) {
            resultsByOutputVariable.put(outputVariableNameFromFIS, getLinguisticTermForOutputVariable(outputVariableNameFromFIS));
        }
        return resultsByOutputVariable;
    }

    private String getLinguisticTermForOutputVariable(String outputVariableNameFromFIS) {
        Variable resultAsFuzzyVariable = fuzzyInferenceSystem.getVariable(outputVariableNameFromFIS);

        log.debug("Output variable: {}", outputVariableNameFromFIS);
        log.debug("Defuzzifier: {}", resultAsFuzzyVariable.getDefuzzifier().getClass().getSimpleName());
        log.debug("Defuzzified value: {}", resultAsFuzzyVariable.getLatestDefuzzifiedValue());

        // For discrete defuzzifiers such as COGS, select the linguistic term whose
        // singleton position is closest to the defuzzified value.
        if (resultAsFuzzyVariable.getDefuzzifier().isDiscrete()) {
            return getLinguisticTermForOutputVariableCOGS(resultAsFuzzyVariable);
        }

        // For continuous defuzzifiers such as COG, select the linguistic term
        // with the highest membership degree at the defuzzified value.
        return getLinguisticTermForOutputVariableCOG(resultAsFuzzyVariable);
    }

    private String getLinguisticTermForOutputVariableCOGS(Variable resultAsFuzzyVariable) {
        Map<Double, String> singletonValues = new LinkedHashMap<>();

        // Each linguistic term is represented by a fixed position on the X-axis.
        // Store these positions together with their corresponding linguistic term names.
        resultAsFuzzyVariable.getLinguisticTerms().forEach((linguisticTermName, linguisticTerm) -> {
            double xAxisPosition = getSingletonValue(linguisticTerm.getMembershipFunction());
            singletonValues.put(xAxisPosition, linguisticTermName);

            if (log.isDebugEnabled()) {
                log.debug("X-axis position: {}", xAxisPosition);
                log.debug("Activation degree: {}",
                        ((DefuzzifierDiscrete) resultAsFuzzyVariable.getDefuzzifier())
                                .getDiscreteValue(xAxisPosition));
            }
        });

        // The defuzzified value may lie between two singleton positions.
        // Find the singleton position closest to this value.
        double nearestSingletonValue = findSingletonValueThatIsNearestToCogsCrispValue(
                List.copyOf(singletonValues.keySet()),
                resultAsFuzzyVariable.getLatestDefuzzifiedValue()
        );

        log.debug("Nearest singleton value: {}", nearestSingletonValue);
        log.debug("Selected linguistic term: {}", singletonValues.get(nearestSingletonValue));

        return singletonValues.get(nearestSingletonValue);
    }

    private String getLinguisticTermForOutputVariableCOG(Variable resultAsFuzzyVariable) {
        // Evaluate the membership degree of each linguistic term at the defuzzified
        // value and select the term with the highest membership degree.
        return resultAsFuzzyVariable.getLinguisticTerms().entrySet().stream()
                // Map each linguistic term to its corresponding membership degree
                .map(linguisticTermWithMembershipDegree -> Map.entry(
                        // The key is the linguistic term name
                        linguisticTermWithMembershipDegree.getKey(),
                        // The value is the activation/membership degree of the term
                        linguisticTermWithMembershipDegree.getValue()
                                .getMembershipFunction()
                                .membership(resultAsFuzzyVariable.getLatestDefuzzifiedValue())
                ))
                // Identify the linguistic term with the highest membership degree
                .max(Map.Entry.comparingByValue())
                .orElseThrow()
                .getKey();
    }

    private double getSingletonValue(MembershipFunction membershipFunction) {
        // A singleton is defined by a single position on the X-axis.
        // This position is stored at index 0 of the discrete membership function.
        return ((MembershipFunctionDiscrete) membershipFunction).valueX(0);
    }

    private static double findSingletonValueThatIsNearestToCogsCrispValue(
            List<Double> singletonValues, double crispValueBasedOnCOGS) {
        // Calculate the absolute distance between each singleton and the crisp
        // value obtained from COGS, and return the singleton with the smallest distance.
        return singletonValues.stream()
                .min(Comparator.comparingDouble(singletonValue ->
                        Math.abs(singletonValue - crispValueBasedOnCOGS)))
                .orElseThrow();
    }

    /**
     * Sets input parameters to the Fuzzy Inference System (FIS).
     *
     * @param slidingDecisionInputParameters The input parameters from the sliding decision request.
     */
    private void setInputParametersToFuzzyInferenceSystem(Map<String, Object> slidingDecisionInputParameters) {
        slidingDecisionInputParameters.forEach((parameterName, parameterValue) -> {
            if (parameterValue instanceof Number parameterValueAsNumber) {
                fuzzyInferenceSystem.getVariable(parameterName).setValue(parameterValueAsNumber.doubleValue());
            } else {
                throw new InvalidInputParameterException(
                        "Invalid sliding decision input: The parameter '" + parameterName + "' must be a number."
                );
            }
        });
    }

    /**
     * Reads the explanation for the sliding decision.
     *
     * @return SlidingDecisionExplanation containing explanation of the input variables, applied rules and output variables.
     */
    private SlidingDecisionExplanation readSlidingDecisionExplanationFromFuzzyInferenceSystem() {
        var functionBlock = fuzzyInferenceSystem.getFunctionBlock(null); // selects the default function block
        return new SlidingDecisionExplanation(extractFuzzyVariableExplanation(functionBlock, Variable::isInput),
                getAppliedRules(functionBlock),
                extractFuzzyVariableExplanation(functionBlock, Variable::isOutput));
    }

    /**
     * extracts explanation for all fuzzy variables that match the given filter.
     */
    private Map<String, VariableExplanation> extractFuzzyVariableExplanation(FunctionBlock functionBlock, Predicate<Variable> variableFilter) {
        return functionBlock.getVariables().values().stream()
                .filter(variableFilter)
                // return the map with fuzzy variables name, value and linguistic terms (term name and membership value).
                .collect(Collectors.toMap(
                        Variable::getName,
                        fuzzyVariable -> new VariableExplanation(
                                fuzzyVariable.getValue(),
                                extractLinguisticTermNameAndMembershipValue(fuzzyVariable)
                        )));
    }

    private Map<String, Double> extractLinguisticTermNameAndMembershipValue(Variable fuzzyVariable) {
        return fuzzyVariable.getLinguisticTerms().entrySet().stream()
                // filter the linguistic term which has the membership value greater than 0
                .filter(linguisticTerm -> linguisticTerm.getValue().getMembershipFunction().membership(fuzzyVariable.getValue()) > 0)
                // return the map of linguistic name and membership value.
                .collect(Collectors.toMap(
                        Map.Entry::getKey, // Linguistic term name
                        linguisticTerm -> linguisticTerm.getValue().getMembershipFunction().membership(fuzzyVariable.getValue())
                ));
    }

    private List<RuleExplanation> getAppliedRules(FunctionBlock functionBlock) {
        return functionBlock.getRuleBlocks().values().stream()
                .flatMap(ruleBlock -> ruleBlock.getRules().stream())
                // filters the rules with a degree of support greater than zero.
                .filter(rule -> rule.getDegreeOfSupport() > 0)
                .map(rule -> new RuleExplanation(
                        rule.getName(),
                        "IF " + rule.getAntecedents().toString(),
                        "THEN " + rule.getConsequents().toString(),
                        Double.toString(rule.getWeight()),
                        Double.toString(rule.getDegreeOfSupport())
                ))
                .collect(Collectors.toList());
    }
}
