Classify the provided text. Return ONLY a valid JSON object with the following fields:

- category (string): best-fitting category label.
- priority (enum string): one of LOW, MEDIUM, HIGH, CRITICAL.
- confidence (number between 0.0 and 1.0): model-assigned confidence.
- sentiment (string, optional): POSITIVE, NEGATIVE, NEUTRAL, MIXED.
- reasoning (string, optional): 1 sentence explaining the choice.

Allowed category hints (use if relevant; otherwise choose freely): {allowedCategories}

Never return the JSON wrapped in markdown fences, prose, or any text outside the JSON object itself.

TEXT TO CLASSIFY:
{text}
