/*
Generates diverse alternatives between two selected points
- builds terrain routing graph
- searches for routes using different optimization strategies
- removes geometrically similar alternatives
- returns up to configured maximum number of routes
*/

package geodesy.roadalignment.service;

import geodesy.roadalignment.config.AlignmentProperties;
import geodesy.roadalignment.model.ProjectPoint;
import geodesy.roadalignment.model.Triangle;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class AlignmentRouteGenerationService {

    private static final Logger logger = LoggerFactory.getLogger(AlignmentRouteGenerationService.class);

    private static final double COLLINEARITY_TOLERANCE = 1e-9;
    private static final int ROUTE_COMPARISON_SAMPLES = 21;

    private final TerrainRoutingGraphService routingGraphService;
    private final AlignmentPathfinderService pathfinderService;
    private final AlignmentProperties alignmentProperties;

    public AlignmentRouteGenerationService(TerrainRoutingGraphService routingGraphService,
                                           AlignmentPathfinderService pathfinderService,
                                           AlignmentProperties alignmentProperties) {
        this.routingGraphService = routingGraphService;
        this.pathfinderService = pathfinderService;
        this.alignmentProperties = alignmentProperties;
    }

    public List<List<ProjectPoint>> generateAlternatives(ProjectPoint start, ProjectPoint end, List<Triangle> triangles) {

        validateEndpoints(start, end);

        if (distance2D(start, end) <= alignmentProperties.samePointTolerance()) {
            throw new IllegalArgumentException("The start and end points must be different.");
        }

        TerrainRoutingGraph graph = routingGraphService.buildRoutingGraph(triangles);

        int startId = graph.addNode(start);
        int endId = graph.addNode(end);

        connectEndpointToGrid(graph, startId);
        connectEndpointToGrid(graph, endId);

        if (distance2D(start, end) <= graph.getGridSpacing() * 2.0) {
            graph.addUndirectedEdge(startId, endId);
        }

        List<AlignmentPathfinderService.SearchProfile> strategies = createSearchProfile(start, end, graph.getGridSpacing());

        List<List<ProjectPoint>> alternatives = new ArrayList<>();

        Set<String> signatures = new HashSet<>();

        Map<Long, Integer> edgeUsage = new HashMap<>();

        double minimumSeparation = graph.getGridSpacing();

        for (int attempt = 0;
             attempt < alignmentProperties.maxSearchAttempts()
                     && alternatives.size() < alignmentProperties.maxAlternatives();
             attempt++) {

            AlignmentPathfinderService.SearchProfile strategy = strategies.get(attempt % strategies.size());

            List<Integer> path = pathfinderService.findPath(graph, startId, endId, start, end, edgeUsage, strategy);

            if (path.isEmpty()) {
                break;
            }

            List<ProjectPoint> route = simplifyPath(convertPathToPoints(graph, path, start, end));

            String signature = createRouteSignature(route);

            boolean unique = signatures.add(signature);
            boolean sufficientlyDifferent = isGeometricallyDistinct(route, alternatives, minimumSeparation);

            if (unique && sufficientlyDifferent) {
                alternatives.add(List.copyOf(route));
                logger.debug("Accepted route candidate {} using search strategy {}.", alternatives.size(), attempt % strategies.size() + 1);
            }

            // penalize attempted paths to encourage subsequent searches to explore other edges
            increaseEdgeUsage(path, edgeUsage);
        }

        logger.info("Alignment route generation completed: {} alternative(s), {} search attempt(s).",
                alternatives.size(), Math.min(alignmentProperties.maxSearchAttempts(), alternatives.size() == alignmentProperties.maxAlternatives() ? alignmentProperties.maxSearchAttempts() : alignmentProperties.maxSearchAttempts()));

        return alternatives.stream().map(List::copyOf).toList();
    }

    // creates search profiles for different route optimization strategies
    private List<AlignmentPathfinderService.SearchProfile> createSearchProfile(ProjectPoint start, ProjectPoint end, double gridSpacing) {

        double slope = alignmentProperties.slopeWeight();
        double elevation = alignmentProperties.elevationWeight();

        double corridorScale = Math.max(gridSpacing * 2.0, distance2D(start, end) * 0.05);

        double corridorOffset = corridorScale;

        return List.of(
                // minimum horizontal distance
                new AlignmentPathfinderService.SearchProfile(0.0, 0.0, 0.0, 0.0, corridorScale),

                // considers both terrain slope and elevation deviation
                new AlignmentPathfinderService.SearchProfile(slope, elevation, 0.0, 0.0, corridorScale),

                // prefers gentler natural terrain slopes
                new AlignmentPathfinderService.SearchProfile(slope * 4.0, elevation * 0.25, 0.0, 0.0, corridorScale),

                // gives greater importance to elevation deviation
                new AlignmentPathfinderService.SearchProfile(slope * 0.5, elevation * 3.0, 0.0, 0.0, corridorScale),

                // explores a corridor on one side of direct line
                new AlignmentPathfinderService.SearchProfile(slope, elevation, 2.5, -corridorOffset, corridorScale),

                // explores a corridor on opposite side
                new AlignmentPathfinderService.SearchProfile(slope, elevation, 2.5, corridorOffset, corridorScale),

                // combines terrain and elevation criteria
                new AlignmentPathfinderService.SearchProfile(slope * 1.5, elevation * 1.5, 0.25, 0.0, corridorScale)
        );
    }

    // validates the selected endpoints coordinates
    private void validateEndpoints(ProjectPoint start, ProjectPoint end) {

        if (start == null || end == null) {
            throw new IllegalArgumentException("Start and end points are required.");
        }

        if (!Double.isFinite(start.x())
                || !Double.isFinite(start.y())
                || !Double.isFinite(start.z())
                || !Double.isFinite(end.x())
                || !Double.isFinite(end.y())
                || !Double.isFinite(end.z())) {

            throw new IllegalArgumentException("Start and end coordinates must be finite.");
        }
    }

    // connects a virtual endpoint to nearby terrain grid nodes
    private void connectEndpointToGrid(TerrainRoutingGraph graph, int endpointId) {

        ProjectPoint endpoint = graph.getNode(endpointId);

        List<Integer> candidates = new ArrayList<>();

        // search only terrain nodes, excluding virtual endpoint nodes
        for (int nodeId = 0; nodeId < graph.getGridNodeCount(); nodeId++) {
            ProjectPoint candidate = graph.getNode(nodeId);

            if (distance2D(endpoint, candidate) <= graph.getGridSpacing() * 2.0) {
                candidates.add(nodeId);
            }
        }

        candidates.sort(Comparator.comparingDouble(nodeId -> distance2D(endpoint, graph.getNode(nodeId))));

        int limit = Math.min(alignmentProperties.maxEndpointConnections(), candidates.size());

        for (int i = 0; i < limit; i++) {
            graph.addUndirectedEdge(endpointId, candidates.get(i));
        }
    }

    // converts graph nodes identifiers into route coordinates
    private List<ProjectPoint> convertPathToPoints(TerrainRoutingGraph graph, List<Integer> path, ProjectPoint start, ProjectPoint end) {

        List<ProjectPoint> points = new ArrayList<>();
        points.add(start);

        for (int i = 1; i < path.size() - 1; i++) {
            points.add(graph.getNode(path.get(i)));
        }

        points.add(end);

        return points;
    }

    // removes points that do not change the route direction
    private List<ProjectPoint> simplifyPath(List<ProjectPoint> points) {

        if (points.size() <= 2) {
            return points;
        }

        List<ProjectPoint> simplified = new ArrayList<>();
        simplified.add(points.getFirst());

        for (int i = 1; i < points.size() - 1; i++) {
            ProjectPoint previous = simplified.getLast();
            ProjectPoint current = points.get(i);
            ProjectPoint next = points.get(i + 1);

            double firstDx = current.x() - previous.x();
            double firstDy = current.y() - previous.y();

            double secondDx = next.x() - current.x();
            double secondDy = next.y() - current.y();

            double cross = firstDx * secondDy - firstDy * secondDx;
            double dot = firstDx * secondDx + firstDy * secondDy;

            double firstLength = Math.hypot(firstDx, firstDy);
            double secondLength = Math.hypot(secondDx, secondDy);

            boolean hasNonZeroSegments = firstLength > 0.0 && secondLength > 0.0;

            boolean isCollinear = hasNonZeroSegments && Math.abs(cross) <= COLLINEARITY_TOLERANCE * firstLength * secondLength;

            if (!isCollinear || dot < 0.0) {
                simplified.add(current);
            }
        }

        simplified.add(points.getLast());

        return simplified;
    }

    // checks if a candidate is sufficiently different from existing routes
    private boolean isGeometricallyDistinct(List<ProjectPoint> candidate, List<List<ProjectPoint>> existingRoutes, double minimumSeparation) {

        for (List<ProjectPoint> existing : existingRoutes) {

            double averageSeparation = calculateAverageRouteSeparation(candidate, existing);

            if (averageSeparation < minimumSeparation) {
                return false;
            }
        }

        return true;
    }

    // compares routes at equal fractions of their total horizontal length
    private double calculateAverageRouteSeparation(List<ProjectPoint> first, List<ProjectPoint> second) {

        double totalDistance = 0.0;

        for (int i = 0; i < ROUTE_COMPARISON_SAMPLES; i++) {

            double fraction = (double) i / (ROUTE_COMPARISON_SAMPLES - 1);

            ProjectPoint firstPoint = pointAtFraction(first, fraction);
            ProjectPoint secondPoint = pointAtFraction(second, fraction);

            totalDistance += distance2D(firstPoint, secondPoint);
        }

        return totalDistance / ROUTE_COMPARISON_SAMPLES;
    }

    // interpolates a point at a normalized position along a route
    private ProjectPoint pointAtFraction(List<ProjectPoint> route, double fraction) {

        double totalLength = calculateRouteLength(route);
        double targetDistance = totalLength * fraction;

        double accumulatedDistance = 0.0;

        for (int i = 1; i < route.size(); i++) {

            ProjectPoint first = route.get(i - 1);
            ProjectPoint second = route.get(i);

            double segmentLength = distance2D(first, second);

            if (accumulatedDistance + segmentLength >= targetDistance) {

                double localFraction = segmentLength == 0.0 ? 0.0 : (targetDistance - accumulatedDistance) / segmentLength;

                return new ProjectPoint(
                        first.x() + localFraction * (second.x() - first.x()),
                        first.y() + localFraction * (second.y() - first.y()),
                        first.z() + localFraction * (second.z() - first.z())
                );
            }

            accumulatedDistance += segmentLength;
        }

        return route.getLast();
    }

    private double calculateRouteLength(List<ProjectPoint> route) {

        double length = 0.0;

        for (int i = 1; i < route.size(); i++) {
            length += distance2D(route.get(i - 1), route.get(i));
        }

        return length;
    }

    // increases usage counts for every edge in an attempted path
    private void increaseEdgeUsage(List<Integer> path, Map<Long, Integer> edgeUsage) {

        for (int i = 0; i < path.size() - 1; i++) {

            long key = TerrainRoutingGraph.edgeKey(path.get(i), path.get(i + 1));

            edgeUsage.merge(key, 1, Integer::sum);
        }
    }

    // creates a signature to identify duplicate routes
    private String createRouteSignature(List<ProjectPoint> route) {

        StringBuilder signature = new StringBuilder();

        for (ProjectPoint point : route) {
            signature.append(Math.round(point.x() * 1000))
                    .append(',')
                    .append(Math.round(point.y() * 1000))
                    .append(';');
        }

        return signature.toString();
    }

    private double distance2D(ProjectPoint first, ProjectPoint second) {
        return Math.hypot(
                first.x() - second.x(),
                first.y() - second.y()
        );
    }
}
