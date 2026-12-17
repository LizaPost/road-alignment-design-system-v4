/*
Finds paths through a terrain routing graph
*/

package geodesy.roadalignment.service;

import geodesy.roadalignment.config.AlignmentProperties;
import geodesy.roadalignment.model.ProjectPoint;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class AlignmentPathfinderService {

    private final AlignmentProperties alignmentProperties;

    public AlignmentPathfinderService(AlignmentProperties alignmentProperties) {
        this.alignmentProperties = alignmentProperties;
    }

    // finds the lowest-cost path using selected search strategy
    public List<Integer> findPath(TerrainRoutingGraph graph,
                                  int startId,
                                  int endId,
                                  ProjectPoint start,
                                  ProjectPoint end,
                                  Map<Long, Integer> edgeUsage,
                                  SearchProfile searchProfile) {

        int nodeCount = graph.getNodeCount();

        double[] costs = new double[nodeCount];
        int[] previous = new int[nodeCount];
        boolean[] visited = new boolean[nodeCount];

        Arrays.fill(costs, Double.POSITIVE_INFINITY);
        Arrays.fill(previous, -1);

        PriorityQueue<SearchState> open = new PriorityQueue<>(Comparator.comparingDouble(SearchState::estimatedTotalCost));

        costs[startId] = 0.0;

        open.add(new SearchState(startId, 0.0, heuristic(graph.getNode(startId), graph.getNode(endId))));

        while (!open.isEmpty()) {
            SearchState state = open.poll();
            int currentId = state.nodeId();

            if (state.costSoFar() > costs[currentId]) {
                continue;
            }

            if (visited[currentId]) {
                continue;
            }

            if (currentId == endId) {
                return reconstructPath(previous, endId);
            }

            visited[currentId] = true;

            ProjectPoint current = graph.getNode(currentId);

            for (int neighborId : graph.getNeighbors(currentId)) {
                if (visited[neighborId]) {
                    continue;
                }

                ProjectPoint neighbor = graph.getNode(neighborId);

                double edgeCost = calculateEdgeCost(current, neighbor, start, end, searchProfile);

                if (!Double.isFinite(edgeCost) || edgeCost < 0.0) {
                    continue;
                }

                int uses = edgeUsage.getOrDefault(TerrainRoutingGraph.edgeKey(currentId, neighborId), 0);

                if (uses > 0) {
                    double reusePenalty = Math.pow(alignmentProperties.reusedEdgePenalty(), uses);

                    if (!Double.isFinite(reusePenalty)) {
                        continue;
                    }

                    edgeCost *= reusePenalty;

                    if (!Double.isFinite(edgeCost)) {
                        continue;
                    }
                }

                double tentativeCost = costs[currentId] + edgeCost;

                if (!Double.isFinite(tentativeCost)) {
                    continue;
                }

                if (tentativeCost < costs[neighborId]) {
                    costs[neighborId] = tentativeCost;
                    previous[neighborId] = currentId;

                    double estimatedTotal = tentativeCost + heuristic(neighbor, graph.getNode(endId));

                    if (Double.isFinite(estimatedTotal)) {
                        open.add(new SearchState(neighborId, tentativeCost, estimatedTotal));
                    }
                }
            }
        }

        return Collections.emptyList();
    }

    // calculates the cost of traversing one terrain graph edge
    private double calculateEdgeCost(
            ProjectPoint first,
            ProjectPoint second,
            ProjectPoint start,
            ProjectPoint end,
            SearchProfile searchProfile) {

        double length = distance2D(first, second);

        if (length < alignmentProperties.samePointTolerance()) {
            return 0.0;
        }

        double slope = Math.abs(second.z() - first.z()) / length;

        double referenceAverage = (referenceElevation(first, start, end) + referenceElevation(second, start, end)) / 2.0;

        double terrainAverage = (first.z() + second.z()) / 2.0;

        // considers elevation deviations both above and below reference line
        double elevationDeviation = Math.abs(terrainAverage - referenceAverage);

        //double excessElevation = Math.max(0.0, terrainAverage - referenceAverage);

        double normalizedElevationDeviation = elevationDeviation / alignmentProperties.elevationScale();

        double slopePenalty = searchProfile.slopeWeight() * slope * slope;

        double elevationPenalty = searchProfile.elevationWeight()
                * normalizedElevationDeviation * normalizedElevationDeviation;

        double corridorPenalty = calculateCorridorPenalty(first, second, start, end, searchProfile);

        double cost = length * (1.0 + slopePenalty + elevationPenalty + corridorPenalty);

        return Double.isFinite(cost) ? cost : Double.POSITIVE_INFINITY;
    }

    // calculates penalty for deviating from preferred lateral corridor
    private double calculateCorridorPenalty(ProjectPoint first,
                                            ProjectPoint second,
                                            ProjectPoint start,
                                            ProjectPoint end,
                                            SearchProfile searchProfile) {

        if (searchProfile.corridorWeight() == 0.0) {
            return 0.0;
        }

        ProjectPoint midpoint = new ProjectPoint((first.x() + second.x()) / 2.0,
                (first.y() + second.y()) / 2.0,
                (first.z() + second.z()) / 2.0);

        double dx = end.x() - start.x();
        double dy = end.y() - start.y();

        double baselineLength = Math.hypot(dx, dy);

        if (baselineLength < alignmentProperties.samePointTolerance()) {
            return 0.0;
        }

        // signed perpendicular distance from direct start-end line
        double lateralOffset = (dx * (midpoint.y() - start.y()) - dy * (midpoint.x() - start.x())) / baselineLength;
        double deviation = Math.abs(lateralOffset - searchProfile.targetLateralOffset());
        double normalizedDeviation = deviation / searchProfile.corridorScale();

        return searchProfile.corridorWeight() * normalizedDeviation * normalizedDeviation;
    }

    // calculates interpolated reference elevation at a point
    private double referenceElevation(ProjectPoint point, ProjectPoint start, ProjectPoint end) {

        double dx = end.x() - start.x();
        double dy = end.y() - start.y();

        double length = Math.hypot(dx, dy);

        if (length < alignmentProperties.samePointTolerance()) {
            return start.z();
        }

        double unitX = dx / length;
        double unitY = dy / length;

        double projectionDistance = ((point.x() - start.x()) * unitX + (point.y() - start.y()) * unitY);

        double fraction = projectionDistance / length;

        fraction = Math.max(0.0, Math.min(1.0, fraction));

        return start.z() + fraction * (end.z() - start.z());
    }

    // estimates the remaining cost using horizontal Euclidean distance
    private double heuristic(ProjectPoint first, ProjectPoint second) {

        return distance2D(first, second);
    }

    // reconstructs the path
    private List<Integer> reconstructPath(int[] previous, int endId) {

        List<Integer> path = new ArrayList<>();
        int current = endId;

        while (current != -1) {
            path.add(current);
            current = previous[current];
        }

        Collections.reverse(path);
        return path;
    }

    // calculates horizontal Euclidean distance between 2 points
    private double distance2D(ProjectPoint first, ProjectPoint second) {

        return Math.hypot(first.x() - second.x(), first.y() - second.y());
    }

    // parameters that define behavior of one search strategy
    public record SearchProfile (double slopeWeight,
                                 double elevationWeight,
                                 double corridorWeight,
                                 double targetLateralOffset,
                                 double corridorScale) {

        public SearchProfile {
            if (!Double.isFinite(slopeWeight) || slopeWeight < 0.0
                    || !Double.isFinite(elevationWeight) || elevationWeight < 0.0
                    || !Double.isFinite(corridorWeight) || corridorWeight < 0.0
                    || !Double.isFinite(targetLateralOffset)
                    || !Double.isFinite(corridorScale)
                    || corridorScale <= 0.0) {

                throw new IllegalArgumentException("Search profile parameters must be finite and valid.");
            }
        }
    }

    // represents a node currently considered by algorithm
    private record SearchState(
            int nodeId,
            double costSoFar,
            double estimatedTotalCost
    ) {
    }
}
