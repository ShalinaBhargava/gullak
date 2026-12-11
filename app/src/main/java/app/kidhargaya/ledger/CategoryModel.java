package app.kidhargaya.ledger;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

final class CategoryModel {
    static final String OTHER = "Other";
    static final String INCOME = "Income";
    static final String REFUND = "Refund";
    static final String TRANSFER = "Own transfer";
    static final String LOAN = "Loan repayment";
    static final String[] LABELS = {OTHER, "Food", "Groceries", "Transport", "Bills", "Shopping",
            "Health", "Entertainment", "Education", LOAN, INCOME, REFUND, TRANSFER};

    private static final String[][] TRAINING = {
            {"Food", "zomato swiggy restaurant takeaway cafe coffee lunch dinner bakery pizza biryani tiffin canteen",
                    "food delivery dining tea dosa meal", "food order restaurant cafe"},
            {"Groceries", "blinkit zepto instamart bigbasket grocery groceries supermarket dmart kirana vegetables milk",
                    "grocery store reliance fresh", "swiggy instamart grocery"},
            {"Transport", "uber ola rapido metro irctc railway train toll fastag parking petrol diesel fuel",
                    "bus taxi cab recharge", "petrol pump fuel parking"},
            {"Bills", "electricity water broadband internet mobile recharge airtel jio rent insurance utility gas",
                    "electricity bill piped gas broadband rent", "utility bill housing rent"},
            {"Shopping", "amazon amzn flipkart myntra ajio meesho nykaa apparel electronics clothing footwear",
                    "online store ecommerce purchase", "shopping retail fashion clothing"},
            {"Health", "pharmacy hospital doctor clinic apollo medplus netmeds wellness medicines medicine dental",
                    "diagnostic lab health checkup", "medical pharmacy hospital"},
            {"Entertainment", "netflix spotify hotstar prime cinema bookmyshow movie theatre gaming subscription",
                    "music subscription concert tickets", "movie ticket entertainment cinema"},
            {"Education", "school college university tuition course coaching exam udemy coursera",
                    "school fees tuition textbook", "college course tuition"},
            {LOAN, "emi loan installment instalment repayment mortgage principal prepayment",
                    "loan emi personal loan", "loan repayment emi"}
    };
    private static final Pattern WORDS = Pattern.compile("[\\p{L}]{2,}");
    private static final Pattern OWN_TRANSFER = Pattern.compile("\\b(?:self transfer|own account transfer|between your accounts)\\b");
    private static final Pattern REFUND_WORD = Pattern.compile("\\b(?:refund(?:ed)?|reversal|reversed|cashback)\\b");
    private static final Set<String> VOCABULARY = new HashSet<>();
    private static final Map<String, Map<String, Integer>> COUNTS = new HashMap<>();
    private static final Map<String, Integer> TOTALS = new HashMap<>();

    static {
        for (String[] examples : TRAINING) {
            Map<String, Integer> counts = new HashMap<>();
            int total = 0;
            for (int i = 1; i < examples.length; i++) {
                for (String feature : features(examples[i])) {
                    counts.merge(feature, 1, Integer::sum);
                    total++;
                }
            }
            COUNTS.put(examples[0], counts);
            TOTALS.put(examples[0], total);
            VOCABULARY.addAll(counts.keySet());
        }
    }

    private CategoryModel() {}

    static String classify(String description, boolean income) {
        String normalized = description.toLowerCase(Locale.ROOT);
        if (OWN_TRANSFER.matcher(normalized).find()) return TRANSFER;
        if (income) return REFUND_WORD.matcher(normalized).find() ? REFUND : INCOME;

        Set<String> evidence = features(normalized);
        evidence.retainAll(VOCABULARY);
        if (evidence.isEmpty()) return OTHER;
        String bestLabel = OTHER;
        double best = Double.NEGATIVE_INFINITY;
        double second = Double.NEGATIVE_INFINITY;
        // Multinomial naïve Bayes with equal category priors and Laplace smoothing.
        for (String[] examples : TRAINING) {
            String label = examples[0];
            Map<String, Integer> counts = COUNTS.get(label);
            double score = 0;
            double denominator = TOTALS.get(label) + VOCABULARY.size();
            for (String feature : evidence) {
                score += Math.log((counts.getOrDefault(feature, 0) + 1) / denominator);
            }
            if (score > best) {
                second = best;
                best = score;
                bestLabel = label;
            } else if (score > second) {
                second = score;
            }
        }
        return best - second >= Math.log(1.6) ? bestLabel : OTHER;
    }

    private static Set<String> features(String text) {
        Set<String> tokens = new HashSet<>();
        var matcher = WORDS.matcher(text);
        String previous = null;
        while (matcher.find()) {
            String word = matcher.group();
            tokens.add(word);
            if (previous != null) tokens.add(previous + " " + word);
            previous = word;
        }
        return tokens;
    }
}
