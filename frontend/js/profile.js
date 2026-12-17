/* ------------------------------------------------------------------------------------------
Draws the longitudinal profile for a selected road alignment alternative
- calculates graph dimensions and elevation boundaries based on profile data
- calculates horizontal and vertical graph scales
- draws terrain and design elevation profiles
- draws grid lines, axes, labels, and legend
- draws engineering profile table below the graph
------------------------------------------------------------------------------------------*/

import { PROFILE_CONFIG, PROFILE_SCALE, STYLES } from "./config.js";
import { drawProfileTable } from "./profileTable.js";
import { createSvgElement, addText, getProfileX, getProfileY } from "./svgHelpers.js";

/* -------------------------------- Main drawing function --------------------------------- */

export function drawLongitudinalProfile(alternative) {
    const svg = document.getElementById("profileSvg");
    const profileLayer = document.getElementById("profileLayer");

    if (!svg || !profileLayer) {
        console.warn("Longitudinal profile SVG elements were not found.");
        return;
    }

    profileLayer.replaceChildren();

    if (!alternative || !Array.isArray(alternative.profile) ||
        alternative.profile.length < 2) {
        console.warn("The selected alternative does not contain a valid profile.");
        return;
    }

    const profile = alternative.profile;

    const dimensions = calculateDimensions(profile);

    svg.setAttribute(
        "viewBox",
        `0 0 ${dimensions.width} ${dimensions.totalHeight}`
    );

    svg.setAttribute("width", dimensions.width);
    svg.setAttribute("height", dimensions.totalHeight);

    drawBackground(profileLayer, dimensions);
    drawGrid(profileLayer, dimensions);
    drawProfiles(profileLayer, profile, dimensions);
    drawAxes(profileLayer, dimensions);
    drawLegend(profileLayer);

    drawProfileTable(alternative, dimensions, profileLayer);
}

/* -------------------------------- Graph dimensions -------------------------------------- */

function calculateDimensions(profile) {

    const height = PROFILE_CONFIG.height;
    const startStation = Number(profile[0].station);
    const endStation = Number(profile[profile.length - 1].station);
    const stationRange = endStation - startStation;
    const horizontalScale = PROFILE_SCALE.svgUnitsPerMeter;
    const plotWidth = stationRange * horizontalScale;
    const requiredWidth = PROFILE_CONFIG.margin.left + plotWidth + PROFILE_CONFIG.margin.right;
    const width = Math.max(PROFILE_CONFIG.width, requiredWidth);
    const horizontalOffset = (width - requiredWidth) / 2;
    const plotLeft = PROFILE_CONFIG.margin.left + horizontalOffset;
    const plotRight = plotLeft + plotWidth;
    const plotTop = PROFILE_CONFIG.margin.top;
    const plotBottom = height - PROFILE_CONFIG.margin.bottom;

    const elevations = profile.flatMap(point => [
        Number(point.terrainElevation),
        Number(point.designElevation)
    ]).filter(Number.isFinite);

    let minElevation = Math.min(...elevations);
    let maxElevation = Math.max(...elevations);

    if (minElevation === maxElevation) {
        minElevation -= 1;
        maxElevation += 1;
    }

    const elevationPadding = Math.max((maxElevation - minElevation) * 0.08, 0.5);

    minElevation -= elevationPadding;
    maxElevation += elevationPadding;

    return {
        width,
        height,
        totalHeight: PROFILE_CONFIG.totalHeight,

        plotLeft,
        plotRight,
        plotTop,
        plotBottom,

        startStation,
        endStation,

        minElevation,
        maxElevation,

        /*plotWidth: plotRight - plotLeft,*/
        plotWidth,
        plotHeight: plotBottom - plotTop,

        horizontalScale
    };
}

/* -------------------------------- Background -------------------------------------------- */

function drawBackground(parent, dimensions) {
    const background = createSvgElement("rect", {
        x: 0,
        y: 0,
        width: dimensions.width,
        height: dimensions.totalHeight,
        fill: PROFILE_CONFIG.colors.background
    });

    parent.appendChild(background);
}

/* -------------------------------- Grid -------------------------------------------------- */

function drawGrid(parent, dimensions) {
    const gridGroup = createSvgElement("g", {class: "profile-grid"});

    const elevationSteps = PROFILE_CONFIG.elevationGridSteps;

    for (let index = 0; index <= elevationSteps; index++) {
        const y = dimensions.plotTop +
            (dimensions.plotHeight / elevationSteps) * index;

        gridGroup.appendChild(createSvgElement("line", {
            x1: dimensions.plotLeft,
            y1: y,
            x2: dimensions.plotRight,
            y2: y,
            stroke: PROFILE_CONFIG.colors.grid,
            "stroke-width": STYLES.profileGridWidth
        }));

        const elevation = dimensions.maxElevation -
            ((dimensions.maxElevation - dimensions.minElevation) /
                elevationSteps) * index;

        addText(
            gridGroup,
            dimensions.plotLeft - 10,
            y + 4,
            elevation.toFixed(2),
            {
                class: "profile-axis-label",
                "text-anchor": "end"
            }
        );
    }

    const stationInterval = PROFILE_CONFIG.stationInterval;
    const stationRange = dimensions.endStation - dimensions.startStation;
    const stationCount = Math.floor(stationRange / stationInterval);

    for (let index = 0; index <= stationCount; index++) {
        const station = dimensions.startStation + index * stationInterval;
        const x = getProfileX(station, dimensions);

        gridGroup.appendChild(createSvgElement("line", {
            x1: x,
            y1: dimensions.plotTop,
            x2: x,
            y2: dimensions.plotBottom,
            stroke: PROFILE_CONFIG.colors.grid,
            "stroke-width": STYLES.profileGridWidth,
            "stroke-dasharray": "3 4"
        }));
    }

    parent.appendChild(gridGroup);
}

/* -------------------------------- Terrain and design profiles --------------------------- */

function drawProfiles(parent, profile, dimensions) {
    const terrainPoints = [];
    const designPoints = [];

    profile.forEach(point => {
        const station = Number(point.station);
        const terrainElevation = Number(point.terrainElevation);
        const designElevation = Number(point.designElevation);

        if (!Number.isFinite(station) ||
            !Number.isFinite(terrainElevation) ||
            !Number.isFinite(designElevation)) {
            return;
        }

        terrainPoints.push(
            `${getProfileX(station, dimensions)},${getProfileY(terrainElevation, dimensions)}`
        );

        designPoints.push(
            `${getProfileX(station, dimensions)},${getProfileY(designElevation, dimensions)}`
        );
    });

    parent.appendChild(createSvgElement("polyline", {
        points: terrainPoints.join(" "),
        fill: "none",
        stroke: PROFILE_CONFIG.colors.terrain,
        "stroke-width": STYLES.terrainProfileWidth,
        "stroke-linejoin": "round",
        "stroke-linecap": "round"
    }));

    parent.appendChild(createSvgElement("polyline", {
        points: designPoints.join(" "),
        fill: "none",
        stroke: PROFILE_CONFIG.colors.design,
        "stroke-width": STYLES.designProfileWidth,
        "stroke-linejoin": "round",
        "stroke-linecap": "round"
    }));
}

/* -------------------------------- Axes -------------------------------------------------- */

function drawAxes(parent, dimensions) {
    const axisGroup = createSvgElement("g", {class: "profile-axes"});

    axisGroup.appendChild(createSvgElement("line", {
        x1: dimensions.plotLeft,
        y1: dimensions.plotTop,
        x2: dimensions.plotLeft,
        y2: dimensions.plotBottom,
        stroke: PROFILE_CONFIG.colors.axis,
        "stroke-width": STYLES.profileAxisWidth
    }));

    axisGroup.appendChild(createSvgElement("line", {
        x1: dimensions.plotLeft,
        y1: dimensions.plotBottom,
        x2: dimensions.plotRight,
        y2: dimensions.plotBottom,
        stroke: PROFILE_CONFIG.colors.axis,
        "stroke-width": STYLES.profileAxisWidth
    }));

    addText(
        axisGroup,
        18,
        (dimensions.plotTop + dimensions.plotBottom) / 2,
        "Elevation (m)",
        {
            class: "profile-axis-title",
            transform: `rotate(-90 18 ${(dimensions.plotTop + dimensions.plotBottom) / 2})`,
            "text-anchor": "middle"
        }
    );

    addText(
        axisGroup,
        (dimensions.plotLeft + dimensions.plotRight) / 2,
        dimensions.plotBottom + 35,
        "Station (m)",
        {
            class: "profile-axis-title",
            "text-anchor": "middle"
        }
    );

    parent.appendChild(axisGroup);
}

/* -------------------------------- Legend ------------------------------------------------ */

function drawLegend(parent) {
    const legend = PROFILE_CONFIG.legend;

    const group = createSvgElement("g", {class: "profile-legend"});

    group.appendChild(createSvgElement("line", {
        x1: legend.x,
        y1: legend.y,
        x2: legend.x + legend.lineLength,
        y2: legend.y,
        stroke: PROFILE_CONFIG.colors.terrain,
        "stroke-width": STYLES.terrainProfileWidth
    }));

    addText(
        group,
        legend.x + legend.terrainLabelOffsetX,
        legend.y + 4,
        "Existing Terrain",
        { class: "profile-legend-label" }
    );

    group.appendChild(createSvgElement("line", {
        x1: legend.x + legend.designLineOffsetX,
        y1: legend.y,
        x2: legend.x + legend.designLineOffsetX + legend.lineLength,
        y2: legend.y,
        stroke: PROFILE_CONFIG.colors.design,
        "stroke-width": STYLES.designProfileWidth
    }));

    addText(
        group,
        legend.x + legend.designLabelOffsetX,
        legend.y + 4,
        "Design Profile",
        { class: "profile-legend-label" }
    );

    parent.appendChild(group);
}

