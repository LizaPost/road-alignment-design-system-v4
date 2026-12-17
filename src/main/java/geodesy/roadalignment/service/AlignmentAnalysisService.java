/**/

package geodesy.roadalignment.service;

import geodesy.roadalignment.model.*;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.ToDoubleFunction;

@Service
public class AlignmentAnalysisService {

    private static final int ROUTE_COMPARISON_SAMPLES = 21;

    //private final AlignmentGeneratorService generatorService;
    private final AlignmentService alignmentService;
    private final ProfileService profileService;
    private final EarthworkService earthworkService;

    public AlignmentAnalysisService (AlignmentService alignmentService,
                                     ProfileService profileService,
                                     EarthworkService earthworkService) {
        this.alignmentService = alignmentService;
        this.profileService = profileService;
        this.earthworkService = earthworkService;
    }

    public List<AlignmentAlternative> analyze (List<List<ProjectPoint>> routes, List<Triangle> triangles) {

        //List<List<ProjectPoint>> routes = generatorService.generateAlternatives(start, end, triangles);

        List<RouteAnalysis> analyses = new ArrayList<>(routes.size());

        for (int i = 0; i < routes.size(); i++) {

            String id = "ALT-" + String.format("%02d", i + 1);
            Alignment alignment = alignmentService.createAlignment(id, routes.get(i), triangles);
            List<ProfilePoint> profile = profileService.createProfile(alignment);
            Alignment updatedAlignment = alignmentService.applyDesignProfile(alignment, profile);
            double maximumGrade = profileService.calculateMaximumGrade(profile);
            EarthworkResult earthwork = earthworkService.calculate(updatedAlignment.points());
            TerrainMetrics terrainMetrics = calculateTerrainMetrics(updatedAlignment.points());

            analyses.add(new RouteAnalysis(id, updatedAlignment.points(), profile, updatedAlignment.length(), maximumGrade, earthwork, earthworkService.getRoadWidth(), terrainMetrics.maximumGrade(), terrainMetrics.averageGrade()));
        }

        List<String> names = assignNames(analyses);

        List<AlignmentAlternative> alternatives = new ArrayList<>(analyses.size());

        for (int i = 0; i < analyses.size(); i++) {

            RouteAnalysis route = analyses.get(i);

            alternatives.add(new AlignmentAlternative(route.id(), names.get(i), route.alignmentPoints(), route.profile(), route.length(),route.maximumDesignGrade(), route.earthwork(), route.roadWidth()));
        }
        return List.copyOf(alternatives);
    }

    // calculates natural terrain grades along the horizontal alignment
    private TerrainMetrics calculateTerrainMetrics(List<AlignmentPoint> points) {

        double maximumGrade = 0.0;
        double totalElevationChange = 0.0;
        double totalDistance = 0.0;

        for (int i = 1; i < points.size(); i++) {

            AlignmentPoint first = points.get(i - 1);
            AlignmentPoint second = points.get(i);

            double distance = second.station() - first.station();

            if (distance <= 0.0) {
                continue;
            }

            double elevationChange = Math.abs(second.terrainElevation() - first.terrainElevation());
            double grade = elevationChange / distance * 100.0;

            maximumGrade = Math.max(maximumGrade, grade);

            totalElevationChange += elevationChange;
            totalDistance += distance;
        }

        double averageGrade = totalDistance > 0.0 ? totalElevationChange / totalDistance * 100.0 : 0.0;

        return new TerrainMetrics(maximumGrade, averageGrade);
    }

    // assigns unique descriptive names based on characteristics
    private List<String> assignNames(List<RouteAnalysis> routes) {

        List<String> names = new ArrayList<>(Collections.nCopies(routes.size(), null));

        assignBest(routes, names, RouteAnalysis::length, "Shortest Route");
        assignBest(routes, names, route -> route.earthwork().cutVolume() + route.earthwork().fillVolume(), "Low Earthwork");
        assignBest(routes, names, route -> Math.abs(route.earthwork().netVolume()), "Balanced Earthwork");
        assignBest(routes, names, RouteAnalysis::maximumTerrainGrade, "Terrain-Aware");
        assignBest(routes, names, RouteAnalysis::averageTerrainGrade, "Contour-Following");
        assignBest(routes, names, route -> calculateHybridScore(route, routes), "Hybrid Route");
        assignBest(routes, names, route -> -calculateMinimumRouteSeparation(route, routes), "Alternative Terrain Corridor");

        // preserve descriptive names if more routes are returned
        for (int i = 0; i < names.size(); i++) {

            if (names.get(i) == null) {
                names.set(i, "Alternative Route " + String.format("%02d", i + 1));
            }
        }

        return List.copyOf(names);
    }

    private void assignBest(List<RouteAnalysis> routes, List<String> names, ToDoubleFunction<RouteAnalysis> metric, String name) {

        int bestIndex = -1;
        double bestValue = Double.POSITIVE_INFINITY;

        for (int i = 0; i < routes.size(); i++) {

            if (names.get(i) != null) {
                continue;
            }

            double value = metric.applyAsDouble(routes.get(i));

            if (Double.isFinite(value) && value < bestValue) {
                bestValue = value;
                bestIndex = i;
            }
        }

        if (bestIndex >= 0) {
            names.set(bestIndex, name);
        }
    }

    // calculates normalized combined score for hybrid alternative
    private double calculateHybridScore(
            RouteAnalysis candidate,
            List<RouteAnalysis> routes
    ) {

        double minLength = routes.stream()
                .mapToDouble(RouteAnalysis::length)
                .min().orElse(0.0);

        double maxLength = routes.stream()
                .mapToDouble(RouteAnalysis::length)
                .max().orElse(0.0);

        double minGrade = routes.stream()
                .mapToDouble(RouteAnalysis::maximumTerrainGrade)
                .min().orElse(0.0);

        double maxGrade = routes.stream()
                .mapToDouble(RouteAnalysis::maximumTerrainGrade)
                .max().orElse(0.0);

        double minEarthwork = routes.stream()
                .mapToDouble(this::totalEarthwork)
                .min().orElse(0.0);

        double maxEarthwork = routes.stream()
                .mapToDouble(this::totalEarthwork)
                .max().orElse(0.0);

        return (
                normalize(candidate.length(), minLength, maxLength)
                        + normalize(candidate.maximumTerrainGrade(), minGrade, maxGrade)
                        + normalize(totalEarthwork(candidate), minEarthwork, maxEarthwork)
        ) / 3.0;
    }

    private double normalize(double value, double min, double max) {

        if (max - min < 1e-9) {
            return 0.0;
        }

        return (value - min) / (max - min);
    }

    private double totalEarthwork(RouteAnalysis route) {
        return route.earthwork().cutVolume()
                + route.earthwork().fillVolume();
    }

    // Finds the route that is most spatially separated from the other candidates.
    private double calculateMinimumRouteSeparation(
            RouteAnalysis candidate,
            List<RouteAnalysis> routes
    ) {

        double minimumDistance = Double.POSITIVE_INFINITY;

        for (RouteAnalysis other : routes) {

            if (candidate == other) {
                continue;
            }

            double separation = calculateAverageRouteSeparation(
                    candidate.alignmentPoints(),
                    other.alignmentPoints()
            );

            minimumDistance = Math.min(minimumDistance, separation);
        }

        return Double.isFinite(minimumDistance)
                ? minimumDistance
                : 0.0;
    }

    private double calculateAverageRouteSeparation(
            List<AlignmentPoint> first,
            List<AlignmentPoint> second
    ) {

        double totalDistance = 0.0;

        for (int i = 0; i < ROUTE_COMPARISON_SAMPLES; i++) {

            double fraction = (double) i / (ROUTE_COMPARISON_SAMPLES - 1);

            AlignmentPoint firstPoint = pointAtFraction(first, fraction);
            AlignmentPoint secondPoint = pointAtFraction(second, fraction);

            totalDistance += Math.hypot(
                    firstPoint.x() - secondPoint.x(),
                    firstPoint.y() - secondPoint.y()
            );
        }

        return totalDistance / ROUTE_COMPARISON_SAMPLES;
    }

    private AlignmentPoint pointAtFraction(
            List<AlignmentPoint> points,
            double fraction
    ) {

        if (points.size() == 1) {
            return points.getFirst();
        }

        double totalLength = points.getLast().station();
        double targetStation = totalLength * fraction;

        for (int i = 1; i < points.size(); i++) {

            AlignmentPoint first = points.get(i - 1);
            AlignmentPoint second = points.get(i);

            if (second.station() >= targetStation) {

                double interval = second.station() - first.station();

                double localFraction = interval > 0.0
                        ? (targetStation - first.station()) / interval
                        : 0.0;

                return new AlignmentPoint(
                        targetStation,
                        first.x() + localFraction * (second.x() - first.x()),
                        first.y() + localFraction * (second.y() - first.y()),
                        first.terrainElevation()
                                + localFraction * (second.terrainElevation()
                                - first.terrainElevation()),
                        first.designElevation()
                                + localFraction * (second.designElevation()
                                - first.designElevation())
                );
            }
        }

        return points.getLast();
    }

    private record TerrainMetrics(
            double maximumGrade,
            double averageGrade
    ) {
    }

    private record RouteAnalysis(
            String id,
            List<AlignmentPoint> alignmentPoints,
            List<ProfilePoint> profile,
            double length,
            double maximumDesignGrade,
            EarthworkResult earthwork,
            double roadWidth,
            double maximumTerrainGrade,
            double averageTerrainGrade
    ) {
    }
}
