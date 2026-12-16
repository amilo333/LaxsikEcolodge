package com.laxsik.ecolodge.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import com.laxsik.ecolodge.exception.RoomFilterException;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.stereotype.Component;

@Component
public class RoomFilterBuilder {

    public Criteria buildListCriteria(Map<String, String> params) {
        return combine(
                build(params),
                search(params.get("search"))
        );
    }

    public Criteria build(Map<String, String> params) {
        Double minPrice = optionalNumber(params.get("minPrice"), "room price range", 0, false);
        Double maxPrice = optionalNumber(params.get("maxPrice"), "room price range", 0, false);
        Double minArea = optionalNumber(params.get("minArea"), "room area", 1, false);
        Double maxArea = optionalNumber(params.get("maxArea"), "room area", 1, false);
        Double minCapacity = optionalNumber(params.get("minCapacity"), "room capacity", 1, true);
        String bed = optionalText(params.get("bed"), "bed filter");
        String view = optionalText(params.get("view"), "view filter");
        String hasFireplace = params.get("hasFireplace");

        if ((minPrice != null && maxPrice != null && minPrice > maxPrice)
                || (minArea != null && maxArea != null && minArea > maxArea)) {
            throw new RoomFilterException("Invalid room filter range");
        }

        if (hasFireplace != null && !hasFireplace.isBlank()
                && !hasFireplace.equals("true") && !hasFireplace.equals("false")) {
            throw new RoomFilterException("Invalid fireplace filter");
        }

        List<Criteria> filters = new ArrayList<>();
        addRange(filters, "price", minPrice, maxPrice);
        addRange(filters, "area", minArea, maxArea);

        if (minCapacity != null) {
            filters.add(Criteria.where("capacity").gte(minCapacity.intValue()));
        }
        if (bed != null) {
            filters.add(localizedTextFilter("bed", bed));
        }
        if (view != null) {
            filters.add(localizedTextFilter("views", view));
        }
        if ("true".equals(hasFireplace)) {
            Pattern nonBlank = Pattern.compile("\\S");
            filters.add(new Criteria().orOperator(
                    Criteria.where("fireplace").regex(nonBlank),
                    Criteria.where("translations.vi.fireplace").regex(nonBlank),
                    Criteria.where("translations.en.fireplace").regex(nonBlank)
            ));
        }

        return combine(filters);
    }

    public Criteria search(String search) {
        if (search == null || search.isBlank()) {
            return new Criteria();
        }

        Pattern expression = Pattern.compile(Pattern.quote(search.trim()), Pattern.CASE_INSENSITIVE);
        String[] fields = {
                "title", "bed", "views",
                "translations.vi.title", "translations.en.title",
                "translations.vi.bed", "translations.en.bed",
                "translations.vi.views", "translations.en.views",
                "translations.vi.description", "translations.en.description",
                "translations.vi.bathroom", "translations.en.bathroom",
                "translations.vi.fireplace", "translations.en.fireplace"
        };

        Criteria[] alternatives = new Criteria[fields.length];
        for (int index = 0; index < fields.length; index++) {
            alternatives[index] = Criteria.where(fields[index]).regex(expression);
        }
        return new Criteria().orOperator(alternatives);
    }

    public Criteria combine(Criteria... criteria) {
        List<Criteria> populated = new ArrayList<>();
        for (Criteria item : criteria) {
            if (item != null && !item.getCriteriaObject().isEmpty()) {
                populated.add(item);
            }
        }
        return combine(populated);
    }

    private Criteria combine(List<Criteria> criteria) {
        if (criteria.isEmpty()) {
            return new Criteria();
        }
        if (criteria.size() == 1) {
            return criteria.getFirst();
        }
        return new Criteria().andOperator(criteria.toArray(Criteria[]::new));
    }

    private Criteria localizedTextFilter(String field, String value) {
        Pattern expression = Pattern.compile(Pattern.quote(value), Pattern.CASE_INSENSITIVE);
        return new Criteria().orOperator(
                Criteria.where(field).regex(expression),
                Criteria.where("translations.vi." + field).regex(expression),
                Criteria.where("translations.en." + field).regex(expression)
        );
    }

    private void addRange(List<Criteria> filters, String field, Double minimum, Double maximum) {
        if (minimum == null && maximum == null) {
            return;
        }

        Criteria criteria = Criteria.where(field);
        if (minimum != null) {
            criteria = criteria.gte(minimum);
        }
        if (maximum != null) {
            criteria = criteria.lte(maximum);
        }
        filters.add(criteria);
    }

    private Double optionalNumber(String value, String label, double minimum, boolean integer) {
        if (value == null || value.isBlank()) {
            return null;
        }

        try {
            double parsed = Double.parseDouble(value);
            if (!Double.isFinite(parsed) || parsed < minimum || (integer && parsed != Math.rint(parsed))) {
                throw new NumberFormatException();
            }
            return parsed;
        } catch (NumberFormatException exception) {
            throw new RoomFilterException("Invalid " + label);
        }
    }

    private String optionalText(String value, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }

        String parsed = value.trim();
        if (parsed.length() > 80) {
            throw new RoomFilterException("Invalid " + label);
        }
        return parsed;
    }
}
