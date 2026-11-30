## How to configure the Sliding Work Sharing Management Component

The Sliding Work Sharing (SWS) Management component can be customized to
different application scenarios via configuration files. This tutorial
explains the typical contents of such a configuration file and how to
modify the configuration file to adapt the component.

### Example Application Scenario: AI-supported Truck Scheduling 

The example application scenario that is used in this tutorial can be
summarized as follows:

* In front of a warehouse, there is a queue of trucks delivering input materials for production, waiting to be called in for unloading.
* A specific delivery may become urgent, as the stock of the specific material is getting low in the warehouse. In this case, an AI-based scheduler suggests prioritizing the respective truck, suggesting that it skips the queue.
* Depending on the current situation, this AI-based suggestion may either be *automatically applied*, or *a human should check/confirm* the suggestion.

In this scenario, the SWS Management component shall support the
decision about whether a human should be involved in the truck
reprioritization. It expects input information about the current
situation, e.g. queue position of the truck and the time until the
material is required, then internally applies a set of rules to come to
a suggested decision.

### Overview of a Configuration File

The SWS Management component is configured via FCL (Fuzzy Control
Language) files. A basic example of such an FCL file for our example
application scenario is shown in the following:

```
FUNCTION_BLOCK truckSchedulingSlidingDecisionRules

VAR_INPUT				// Define input variable(s)
	positionOfTruckToBePrioritized : REAL;
END_VAR

VAR_OUTPUT				// Define output variable(s)
	suggestedApproach : REAL;
END_VAR

FUZZIFY positionOfTruckToBePrioritized
    // up to position 5 is near front of the queue, then gradually decreasing up to position 10
	TERM nearFrontOfTheQueue := (5, 1) (10, 0);
END_FUZZIFY

DEFUZZIFY suggestedApproach
	TERM autonomousReprioritization := 1; // automatically apply the suggested reprioritization
	TERM requireHumanApproval := 2;       // ask human to check/confirm the suggestion

	METHOD : COGS;	 // Center of Gravity for Singletons (weighted average calculation)
	DEFAULT := 2;	 // Default value IS 2 (requireHumanApproval if no rule activates defuzzifier)
END_DEFUZZIFY

RULEBLOCK decisionRules
	AND : MIN;
	OR : MAX;

	RULE A : IF positionOfTruckToBePrioritized IS nearFrontOfTheQueue
	                THEN suggestedApproach IS autonomousReprioritization;
	RULE B : IF positionOfTruckToBePrioritized IS NOT nearFrontOfTheQueue
	                THEN suggestedApproach IS requireHumanApproval;
END_RULEBLOCK

END_FUNCTION_BLOCK

```

The individual sections of this file will be explained one by one in the
following, also giving examples how to adjust or extend them.

### Define Input and Output Variables

The following example shows how to define the input variable(s) that the
SWS Management component will process and the type of output that it
shall provide:

```
VAR_INPUT				// Define input variable(s)
	positionOfTruckToBePrioritized : REAL;
END_VAR

VAR_OUTPUT				// Define output variable(s)
	suggestedApproach : REAL;
END_VAR
```

In this simple example, there are only one input variable and one output
variable:

* Input `positionOfTruckToBePrioritized`: the current queue position of the truck that should be prioritized.
* Output `suggestedApproach`: the suggested approach for reprioritization of the truck.

Please note that the input and output variables only support the data
type `REAL`.

### Map the Values of an Input Variable to Fuzzy Categories

For input variables like `positionOfTruckToBePrioritized`, there is
usually no clearly defined borderline between a “truck being near the
front of the queue” and “being further back”. For example, position 5
may be considered near the front, while position 10 it is no longer
considered near the front. The range from positions 5 to 10 represents a
transition. To model this, the FCL allows to map input variables to
so-called *fuzzy categories*. This mapping process, called
*fuzzification*, is based on *membership functions*. An example is given
in the following:

```
FUZZIFY positionOfTruckToBePrioritized
    // up to position 5 is considered near front of the queue, then gradually decreasing up to position 10
	TERM nearFrontOfTheQueue := (5, 1) (10, 0);
END_FUZZIFY
```

For each fuzzy category, indicated by the keyword `TERM`, a membership
function is defined via several tuples that can be read as `(value of
input, degree of membership)`. The membership degree can be between 1
(fully true) and 0 (false). The first tuple is the starting point, and
the last is the end point of the membership function. In this example 
`TERM nearFrontOfTheQueue` is fully true (membership degree = 1) 
for truck 5 and then fades to membership degree 0 at position 10.

This can be visualised as follows:

<img src="figures/positionOfTruckToBePrioritized.png" style="width:60%;height:60%" />

Assuming an example input value of `positionOfTruckToBePrioritized` = 8,
this would belong to the `nearFrontOfTheQueue` category with a membership
degree of 0.4.

Please note that, although not explicitly mentioned in the membership
function:

* all input values lower than 5 will be assigned a membership degree of 1, while
* all input values larger than 10 will be assigned a membership degree of 0.

### Adapt Membership Functions for an Input Variable

Assuming we want to modify the configuration, so that a truck is
considered fully `nearFrontOfTheQueue` up to position 4 and then the
membership degree should fade to 0 at queue position 9, this membership
function would have to be adapted as follows:

```
FUZZIFY positionOfTruckToBePrioritized
    // near front of the queue from position 0 to 4, gradually decreasing to position 9 
	TERM nearFrontOfTheQueue := (4, 1) (9, 0);
END_FUZZIFY
```

This can be visualised as follows:

<img src="figures/adapt-the-membership-input-parameters.png" style="width:60%;height:60%" />

Assuming an input value of 8, this would now belong partially to the
`nearFrontOfTheQueue` category with a membership degree of 0.2.

### Define Rules

So-called *fuzzy rules* are used to check input conditions and suggest
the appropriate output. Each rule is written in the `IF … THEN …` form.

In the example below, the `RULEBLOCK` contains the set of rules that will
be applied to the fuzzified input values.

```
RULEBLOCK decisionRules
	AND : MIN;
	OR : MAX;

	RULE A : IF positionOfTruckToBePrioritized IS nearFrontOfTheQueue
	                THEN suggestedApproach IS autonomousReprioritization;
	RULE B : IF positionOfTruckToBePrioritized IS NOT nearFrontOfTheQueue
	                THEN suggestedApproach IS requireHumanApproval;
END_RULEBLOCK
```

There are two simple rules in this example. `RULE A` suggests *autonomous
reprioritization* when a truck is *near the front of the queue*. `RULE B`
suggests *human approval* when the truck is *not near the front*. The
keyword `NOT` means to calculate the inverse of the membership degree of a
fuzzy input value, i.e. if the membership degree of `nearFrontOfTheQueue`
is 0.2, then the value for `NOT nearFrontOfTheQueue` is 1 - 0.2 = 0.8.

Please note that both rules can get activated at the same time, because
both conditions can be true to a certain degree. Analogous to the
membership degree, which can be between 0 and 1, also the output of an
applicable rule is an activation degree that can be between 0 and 1.

### Define the Defuzzification Approach

After applying all rules, the results are converted back to the final
output value. This process is called *defuzzification*. It maps the
*fuzzy output* of the rules back into a single, actionable decision
value (i.e. the *crisp* decision result). In the example below, the
`DEFUZZIFY` section defines two fixed values that may be suggested by the
SWS management component for the truck reprioritization.

```
DEFUZZIFY suggestedApproach
	TERM autonomousReprioritization := 1; // automatically apply the suggested reprioritization
	TERM requireHumanApproval := 2;       // ask human to check/confirm the suggestion

	METHOD : COGS;	 // Center of Gravity for Singletons (weighted average calculation)
	DEFAULT := 2;	 // Default value IS 2 (requireHumanApproval if no rule activates defuzzifier)
END_DEFUZZIFY
```

In this case, the output categories are defined as singletons[^1]. Each
singleton is represented by one fixed output value, 1 for
`autonomousReprioritization` and 2 for `requireHumanApproval`. They can be
visualised as follows:

<img src="figures/suggestedApproach.png" style="width:60%;height:60%" />

As both membership functions can be true to a certain degree, their
results need to be aggregated via a defuzzification `METHOD`. In our
example, this `METHOD` is `COGS` (centre of gravity for singletons), which
computes the weighted average of the singleton output values, using the
activation degrees of the rules.

For example, in case the truck at queue position 7 should be prioritized
(input value of `positionOfTruckToBePrioritized` is 7), then two outputs
are activated with degrees 0.4 (From `RULE A` with condition
`nearFrontOfTheQueue`) and 0.6 (From `RULE B` with the condition `NOT`
`nearFrontOfTheQueue`), the resulting value is (1 × 0.4 + 2 × 0.6) /
(0.4 + 0.6) = 1.6. The SWS application interprets this numerical result
and returns `requireHumanApproval`.

The `DEFAULT:=2` in the `DEFUZZIFY` block sets a fallback output to be
returned in case that no rules are triggered. Since 2 maps to
`requireHumanApproval`, the system defaults to be “on the safe side” in
uncertain situations. In our example scenario, this will mean that the
human should be involved in the decision in uncertain situations by
default, which is considered best practice for sliding work sharing.

### Add a New Input Variable and Related Rules

Imagine that in addition to the position of the truck in the queue, also
the material urgency should be included in the decision rules. The
assumption is that a truck near the front of the queue may be
reprioritized autonomously when the material is urgently needed.

Adding such a new variable would require changes in three different
parts of the FCL file. The first step would be to add the new input
variable:

```
VAR_INPUT 			// Define input variables
    positionOfTruckToBePrioritized : REAL;
    materialUrgency : REAL; // new input variable
END_VAR
```

For the new input variable `materialUrgency`, we also need to add
membership functions. The following example assumes that up to 2 hours
are considered `critical` while more than 4 hours are considered `moderate`.
In between those two values, there is a transition from `critical` to
`moderate`.

```
// add fuzzification rules for the new variable
FUZZIFY materialUrgency // in hours until material is required
     // critical is from 0 to 2 hours, gradually decreasing to 4 hours
     TERM critical := (2, 1) (4, 0); 
     // moderate starts at more than 2 hours, gradually increasing to 4 hours 
     TERM moderate := (2, 0) (4, 1); 
END_FUZZIFY
```

These membership functions can be visualised as follows:

<img src="figures/materialUrgency.png" style="width:60%;height:60%" />

Although input values lower than 2 are not explicitly mentioned in the
membership function definitions, they will also be fuzzified as
`critical`, while numbers larger than 4 will be fuzzified as `moderate`. To
give some examples for different input values:

* 1.5 hours will be `critical` with a degree of 1
* 3.0 hours will be partly `critical` and partly `moderate`, each with a degree of 0.5
* 4.2 hours will be `moderate` with a degree of 1

The final step is to add rules that consider the new input variable in
their `IF` condition. Two simple example rules are shown in the following.

```
RULE C : IF materialUrgency IS critical
             	THEN suggestedApproach IS autonomousReprioritization;
RULE D : IF materialUrgency IS moderate
             	THEN suggestedApproach IS requireHumanApproval;
```

### Combine Different Input Variables in a Rule

Each of the previous example rules was considering only one input
variable. FCL also allows to combine different input variable conditions
via the keywords `AND` / `OR`. In the following example, the four previously
mentioned rules are combined into two rules:

```
RULEBLOCK No1
    AND : MIN;       // Use the minimum value for AND
    OR : MAX;        // Use the maximum value for OR

    RULE A : IF positionOfTruckToBePrioritized IS nearFrontOfTheQueue
             AND materialUrgency IS critical
             	THEN suggestedApproach IS autonomousReprioritization;
    RULE B : IF positionOfTruckToBePrioritized IS NOT nearFrontOfTheQueue
             AND materialUrgency IS moderate
             	THEN suggestedApproach IS requireHumanApproval;
END_RULEBLOCK
```

Please note that in case of combined input variables, the approach for
membership degree calculation can be defined via `AND : MIN; OR : MAX`.
This means that the minimum value is used in case of conjunction (`AND`),
while the maximum value is used in case of disjunction (`OR`). As an
example for `RULE A`, assume that `positionOfTruckToBePrioritized` = 7 and
`materialUrgency` = 3:

* The condition `positionOfTruckToBePrioritized IS nearFrontOfTheQueue` is true with a degree of 0.4
* The condition `materialUrgency IS critical` is true with a degree of 0.5
* Then the consequence `suggestedApproach IS autonomousReprioritization` will be calculated as *MIN(0.4,0.5)*, i.e. the result of this rule will be 0.4

### Give Different Weights to Different Rules

By default, each rule has the same weight. However, in a specific
application scenario there may be the need to give an emphasis to rules
that should have a stronger influence on the result.

In our example scenario, the rules should be configured to be on the
safe side, i.e. one may want the rule requiring human approval to have a
stronger influence. The keyword `WITH` can be used for this purpose,
assigning a weight between 0 and 1 to each rule:

```
RULE A : IF positionOfTruckToBePrioritized IS nearFrontOfTheQueue
             AND materialUrgency IS critical
              THEN suggestedApproach IS autonomousReprioritization WITH 0.7;
RULE B : IF positionOfTruckToBePrioritized IS NOT nearFrontOfTheQueue
             AND materialUrgency IS moderate
              THEN suggestedApproach IS requireHumanApproval WITH 1.0;
```

### Overview of Final Configuration File

After doing all the modifications explained in the previous steps, the
final configuration file should look like the following:

```
FUNCTION_BLOCK truckSchedulingSlidingDecisionRules	// 

VAR_INPUT				// Define input variable(s)
	positionOfTruckToBePrioritized : REAL;
	materialUrgency : REAL;
END_VAR

VAR_OUTPUT				// Define output variable(s)
	suggestedApproach : REAL;
END_VAR

FUZZIFY positionOfTruckToBePrioritized
    // up to position 4 is considered near front of the queue, then gradually decreasing up to position 9
	TERM nearFrontOfTheQueue := (4, 1) (9, 0);
END_FUZZIFY

FUZZIFY materialUrgency // in hours until the material is required
    TERM critical := (2, 1) (4, 0); // critical is from 0 to 2 hours, gradually decreasing to 4 hours
    TERM moderate := (2, 0) (4, 1); // moderate starts at more than 2 hours, gradually increasing to 4 hours
END_FUZZIFY

DEFUZZIFY suggestedApproach
	TERM autonomousReprioritization := 1; // automatically apply the suggested reprioritization
	TERM requireHumanApproval := 2;       // ask human to check/confirm the suggestion

	METHOD : COGS;		// Center of Gravity for Singletons (weighted average calculation)
	DEFAULT := 2;		// Default value IS 2 (requireHumanApproval if no rule activates defuzzifier)
END_DEFUZZIFY

RULEBLOCK decisionRules
	AND : MIN;
	OR : MAX;

	RULE A : IF positionOfTruckToBePrioritized IS nearFrontOfTheQueue
	            AND materialUrgency IS critical
	                THEN suggestedApproach IS autonomousReprioritization;
	RULE B : IF positionOfTruckToBePrioritized IS NOT nearFrontOfTheQueue
	            AND materialUrgency IS moderate
	                THEN suggestedApproach IS requireHumanApproval;

END_RULEBLOCK

END_FUNCTION_BLOCK
```

### More Information

As the Sliding Work Sharing Management Component is based on jFuzzyLogic, it supports additional FCL features that are not part of this tutorial, e.g. alternative types of membership functions and alternative approaches for defuzzification. You can read more about this in the [jFuzzyLogic manual](https://jfuzzylogic.sourceforge.net/html/manual.html#fcl).

--

[^1]: Singleton: just one number (where singleton membership is 1), see:
    <https://jfuzzylogic.sourceforge.net/html/manual.html#membership>

