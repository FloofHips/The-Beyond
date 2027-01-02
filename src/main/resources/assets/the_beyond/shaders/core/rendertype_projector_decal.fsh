#version 150

#moj_import <the_beyond:rift_light.glsl>

// the slide, the scene's depth, the map (red is distance, green entities, blue distance to blocks) and the next block behind
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform sampler2D Sampler3;
uniform mat4 InverseViewProj;
uniform mat4 ProjectorViewProj;
uniform vec3 ProjectorEye;
uniform vec2 ScreenSize;
uniform vec4 ConeParams;
uniform vec4 ImageRegion;
uniform vec4 Flags;
uniform float DebugMode;

out vec4 fragColor;

vec3 reconstructRel(vec2 uvN, float dN) {
    vec4 ndcN = vec4(uvN * 2.0 - 1.0, dN * 2.0 - 1.0, 1.0);
    vec4 wpN = InverseViewProj * ndcN;
    return wpN.xyz / wpN.w;
}

void main() {
    vec2 uv = gl_FragCoord.xy / ScreenSize;
    float d = texture(Sampler1, uv).r;
    if (d >= 1.0) {
        discard;
    }

    vec4 ndc = vec4(uv * 2.0 - 1.0, d * 2.0 - 1.0, 1.0);
    vec4 wp = InverseViewProj * ndc;
    vec3 worldRel = wp.xyz / wp.w;

    // Iris squeezes the first person hand against the camera, so under a pack the beam would paint the held item
    if (Flags.w > 0.0 && length(worldRel) < Flags.w) {
        discard;
    }

    float maxThrow = ConeParams.y;
    float coneK = ConeParams.x;

    vec2 px = 1.0 / ScreenSize;
    float dL = texture(Sampler1, uv - vec2(px.x, 0.0)).r;
    float dR = texture(Sampler1, uv + vec2(px.x, 0.0)).r;
    float dD = texture(Sampler1, uv - vec2(0.0, px.y)).r;
    float dU = texture(Sampler1, uv + vec2(0.0, px.y)).r;
    bool pickL = dL < 1.0 && (dR >= 1.0 || abs(dL - d) <= abs(dR - d));
    vec3 tX = pickL ? worldRel - reconstructRel(uv - vec2(px.x, 0.0), dL)
            : (dR < 1.0 ? reconstructRel(uv + vec2(px.x, 0.0), dR) - worldRel : vec3(0.0));
    bool pickD = dD < 1.0 && (dU >= 1.0 || abs(dD - d) <= abs(dU - d));
    vec3 tY = pickD ? worldRel - reconstructRel(uv - vec2(0.0, px.y), dD)
            : (dU < 1.0 ? reconstructRel(uv + vec2(0.0, px.y), dU) - worldRel : vec3(0.0));
    vec3 nrmRaw = cross(tX, tY);
    // derivatives mix two planes at an edge, so they only fill a missing normal, and come first since a branch would spoil them
    vec3 nrmQuad = cross(dFdx(worldRel), dFdy(worldRel));
    float nrmLen2 = dot(nrmRaw, nrmRaw);
    vec3 nrm = nrmLen2 > 1e-12 * dot(tX, tX) * dot(tY, tY)
            ? nrmRaw * inversesqrt(nrmLen2)
            : normalize(nrmQuad);
    vec3 toCam = normalize(-worldRel);
    if (dot(nrm, toCam) < 0.0) {
        nrm = -nrm;
    }
    vec3 toLens = normalize(ProjectorEye - worldRel);
    float ndlRaw = dot(nrm, toLens);

    // measured without the normal offset used below, so that the leak gate keeps its margin of four texels
    float coneDist0 = length(worldRel - ProjectorEye);
    float scrEdge = fwidth(coneDist0);
    float throwN0   = coneDist0 / maxThrow;
    float texelWorld0 = coneDist0 * (2.0 * coneK) * ConeParams.w;

    const float BASE_K          = 3.0;
    const float MAX_LEAK_TEX    = 4.0;
    const float NORMAL_OFFSET_K = 2.0;
    const float RPDB_CLAMP_TEX  = 3.0;
    const float BAND_K          = 0.25;

    vec3 rcv = worldRel + nrm * (texelWorld0 * NORMAL_OFFSET_K * clamp(1.0 - abs(ndlRaw), 0.0, 1.0));

    vec4 pc = ProjectorViewProj * vec4(rcv, 1.0);
    if (pc.w <= 0.0) {
        discard;
    }
    vec2 puv = pc.xy / pc.w * 0.5 + 0.5;

    // the picture is placed without the offset, or it would crawl with it
    vec4 pcImg = ProjectorViewProj * vec4(worldRel, 1.0);
    if (pcImg.w <= 0.0) {
        discard;
    }
    vec2 puvImg = pcImg.xy / pcImg.w * 0.5 + 0.5;
    vec2 imgUv = vec2(puvImg.x, 1.0 - puvImg.y);
    if (imgUv.x < ImageRegion.x || imgUv.x > ImageRegion.z || imgUv.y < ImageRegion.y || imgUv.y > ImageRegion.w) {
        discard;
    }

    if (isLost(ProjectorEye, worldRel, nrm)) {
        discard;
    }

    float coneDist = length(rcv - ProjectorEye);
    float throwN = coneDist / maxThrow;

    float texel = ConeParams.w;
    float texelWorld = coneDist * (2.0 * coneK) * ConeParams.w;
    float texelN = texelWorld / maxThrow;

    // receiver-plane depth bias, where each tap compares its distance with the tilted plane of the surface being lit
    vec3 dX = vec3(dFdx(puv), dFdx(throwN));
    vec3 dY = vec3(dFdy(puv), dFdy(throwN));
    float rpdbDet = dX.x * dY.y - dX.y * dY.x;
    bool rpdbValid = abs(rpdbDet) > 1e-12;
    vec2 rpdb = vec2(0.0);
    if (rpdbValid) {
        rpdb = vec2(dY.y * dX.z - dX.y * dY.z,
                    dX.x * dY.z - dY.x * dX.z) / rpdbDet;
    }
    float planeSlopeN = rpdbValid ? min(length(rpdb) * texel, 12.0 * texelN) : 0.0;

    float scrSilT = smoothstep(16.0, 64.0, scrEdge / max(texelWorld0, 1e-6));
    float rpdbCapG = (64.0 * texelN) / (2.0 * texel);
    vec2 rpdbG = clamp(rpdb, vec2(-rpdbCapG), vec2(rpdbCapG)) * (1.0 - scrSilT);
    float planeStepG = length(rpdbG) * texel;

    // the leak gate reads unfiltered texels, since a distance blended with an empty one would let the picture through walls
    ivec2 dmSize = textureSize(Sampler2, 0);
    float stored[9];
    float bbit[9];
    float minStored = 1.0;
    float storedCB = 1.0;
    float storedFar = 1.0039;
    float minStoredEnt = 1.0;
    float maxStored = 0.0;
    // at a grazing angle this texel may hold the rim of a hole, so a tap beside it on the same plane also proves the pixel is lit
    float confirmTol = MAX_LEAK_TEX * texelN + 0.5 * planeStepG + ConeParams.z;
    float confirmFrac = 0.0;
    int si = 0;
    for (int oy = -1; oy <= 1; oy++) {
        for (int ox = -1; ox <= 1; ox++) {
            vec2 t = clamp(puv + vec2(float(ox), float(oy)) * texel, 0.0, 1.0);
            ivec2 itc = clamp(ivec2(t * vec2(dmSize)), ivec2(0), dmSize - ivec2(1));
            vec3 tap = texelFetch(Sampler2, itc, 0).rgb;
            float s = tap.r;
            stored[si] = s;
            bbit[si] = (s <= 1.0) ? tap.g : 0.0;
            si += 1;
            // above 1.0 the texel is empty, and an entity is no match because it can stand on the plane and still hide it
            if (s <= 1.0 && tap.g < 0.5) {
                float shiftG = dot(vec2(float(ox), float(oy)) * texel, rpdbG);
                if (abs(throwN0 + shiftG - s) < confirmTol + 0.5 * abs(shiftG)) {
                    confirmFrac += 1.0;
                }
            }
            minStored = min(minStored, s);
            if (s <= 1.0 && tap.g > 0.5) {
                minStoredEnt = min(minStoredEnt, s);
            }
            if (ox == 0 && oy == 0) {
                storedCB = tap.b;
                storedFar = texelFetch(Sampler3, itc, 0).r;
            }
            maxStored = max(maxStored, s);
        }
    }
    confirmFrac /= 9.0;
    float rescueT = smoothstep(0.0, 0.34, confirmFrac);
    float silT = smoothstep(1.5, 4.5, (maxStored - minStored) / texelN);
    if (!rpdbValid) {
        rpdb = vec2(0.0);
    }
    rpdb *= 1.0 - silT;
    // a diagonal tap adds both axes, so each gets half of the cap. On an entity the slope faded by its own rim comes back
    float rpdbCap = (RPDB_CLAMP_TEX * texelN) / (2.0 * texel);
    rpdb = clamp(rpdb, vec2(-rpdbCap), vec2(rpdbCap));
    if (bbit[4] > 0.5) {
        rpdb = clamp(rpdbG, vec2(-rpdbCap), vec2(rpdbCap));
    }
    float sbias = texelN * BASE_K + ConeParams.z;

    const float FADE_BLOCKS = 0.25;
    float gateN = MAX_LEAK_TEX * texelN;
    float fadeN = (FADE_BLOCKS / maxThrow) * clamp(abs(ndlRaw), 0.1, 1.0);
    // the leak is measured at the center tap, since the nearest of the nine would widen every shadow by a texel
    float storedC = stored[4];
    float leakN = throwN0 - storedC;
    float blockBeyond = (bbit[4] > 0.5) ? storedCB : storedFar;
    bool beyondLeak = leakN > gateN + fadeN + 2.0 * planeSlopeN && confirmFrac < 0.06;
    float leakFade = 1.0 - smoothstep(gateN + 2.0 * planeSlopeN, gateN + 2.0 * planeSlopeN + fadeN, leakN);
    bool anyEntityTap = false;
    for (int k = 0; k < 9; k++) {
        anyEntityTap = anyEntityTap || (bbit[k] > 0.5 && stored[k] + sbias < throwN0);
    }
    bool entityGate = Flags.y > 0.0 && anyEntityTap && throwN0 < 1.0;
    const float SHADOW_REACH = 4.0;
    bool blockShadowCandidate = Flags.y > 0.0 && throwN0 < 1.0 && leakN < (SHADOW_REACH * 2.0) / maxThrow;
    if (beyondLeak && !entityGate && !blockShadowCandidate && DebugMode < 0.5) {
        discard;
    }

    float discN = 0.5 / maxThrow;
    float entBiasN = 0.05 / maxThrow;
    float band = max(mix(BAND_K, 2.0, silT) * texelN, ConeParams.z);
    float entAnyG = 0.0;
    for (int k = 0; k < 9; k++) {
        entAnyG = max(entAnyG, bbit[k]);
    }
    float behindN = max(throwN0 - minStored, 0.0);
    float tapScale = 1.0 + 7.0 * entAnyG * smoothstep(0.0, 0.06, behindN);
    float lit = 0.0;
    float minLit = 1.0;
    float maxLit = 0.0;
    float entityCov = 0.0;
    float entNear = 0.0;
    for (int oy = -1; oy <= 1; oy++) {
        for (int ox = -1; ox <= 1; ox++) {
            vec2 t = clamp(puv + vec2(float(ox), float(oy)) * texel * tapScale, 0.0, 1.0);
            vec2 lin = texture(Sampler2, t).rg;
            float storedLin = lin.r;
            float bbitLin = (storedLin <= 1.0) ? lin.g : 0.0;
            float throwTap = throwN + dot(vec2(float(ox), float(oy)) * texel * tapScale, rpdb);
            // a lit receiver ignores taps on another surface, which would tear a seam into it
            float storedUse = (!beyondLeak && abs(storedLin - storedC) > discN) ? storedC : storedLin;
            float passLit = smoothstep(throwTap - band, throwTap + band,
                    storedUse + sbias + bbitLin * (entBiasN + 2.0 * planeSlopeN));
            lit += passLit;
            minLit = min(minLit, passLit);
            maxLit = max(maxLit, passLit);
            entityCov += bbitLin * (1.0 - passLit);
            entNear += bbitLin;
        }
    }
    lit /= 9.0;
    entityCov /= 9.0;
    entNear /= 9.0;
    if (beyondLeak) {
        lit = 0.0;
    }
    // taps that lie on this surface light it back up, but the center has to agree or every shadow loses its outer texel
    bool centerIsReceiver = leakN <= gateN + fadeN + 2.0 * planeSlopeN;
    lit = max(lit, centerIsReceiver ? rescueT : 0.0);
    if (DebugMode > 1.5 && DebugMode < 2.5) {
        fragColor = vec4(clamp(scrEdge * 4.0, 0.0, 1.0), entNear, smoothstep(0.15, 0.85, lit), 0.85);
        return;
    }
    if (DebugMode > 0.5 && DebugMode < 1.5) {
        fragColor = vec4(clamp(storedC, 0.0, 1.0), smoothstep(0.15, 0.85, lit), clamp(leakN * 16.0, 0.0, 1.0), 0.85);
        return;
    }

    // thin blocks sit right behind their own edges, so the leak fade does not dim a pixel found lit
    leakFade = max(leakFade, smoothstep(0.15, 0.85, lit));

    float imageLit = smoothstep(0.15, 0.85, lit);
    float ndlFade = smoothstep(0.0, 0.15, ndlRaw);
    imageLit *= ndlFade;

    const float RIM_WIDTH = 0.06;
    float edge = min(min(imgUv.x, 1.0 - imgUv.x), min(imgUv.y, 1.0 - imgUv.y));
    float rimW = max(RIM_WIDTH, 1.5 * fwidth(edge));
    float rim = round(smoothstep(0.0, rimW, edge)*3)/3.0;

    if (DebugMode > 2.5) {
        bool slbDbg = blockBeyond <= 1.0 && blockBeyond > storedC + 0.5 / maxThrow
                && throwN0 > blockBeyond + 0.5 / maxThrow && confirmFrac < 0.06;
        fragColor = vec4(ndlFade, leakFade, slbDbg ? 1.0 : (storedFar <= 1.0 ? 0.5 * storedFar : 0.0), 0.85);
        return;
    }

    if (imageLit > 0.0) {
        float texU = (imgUv.x - ImageRegion.x) / (ImageRegion.z - ImageRegion.x);
        float texV = (imgUv.y - ImageRegion.y) / (ImageRegion.w - ImageRegion.y);
        if (Flags.x > 0.5) {
            texV = 1.0 - texV;
        }
        vec4 img = texture(Sampler0, vec2(texU, texV));
        // the position jumps at the silhouette of an entity and would draw teeth. Elsewhere a full fade would outline the blocks
        float scrEdgeRel = scrEdge / max(coneDist0, 1.0);
        float entEdgeFade = mix(1.0, 1.0 - smoothstep(0.05, 0.15, scrEdgeRel),
                max(smoothstep(0.05, 0.3, entNear), entAnyG));
        entEdgeFade = min(entEdgeFade, 1.0 - 0.7 * smoothstep(0.3, 0.8, scrEdgeRel));
        float coneBaseFade = 1.0 - smoothstep(12.5 / maxThrow, 1.0, throwN0);
        float alpha = img.a * Flags.z * 0.8 * imageLit * rim * leakFade * entEdgeFade * coneBaseFade;
        if (alpha < 0.002) {
            discard;
        }
        fragColor = vec4(img.rgb, alpha);
    } else if (Flags.y > 0.0 && throwN0 < 1.0) {
        // one layer for all occluders, so shadows merge. Behind a block it shows only where two rings of taps find light nearby
        bool receiverIsEntity = bbit[4] > 0.5 && leakN < 0.8 / maxThrow && (storedCB - throwN0) > leakN;
        bool selfBlock = bbit[4] < 0.5 && leakN <= 0.25 / maxThrow;
        float occCov = selfBlock ? smoothstep(0.0, 1.0, entityCov) : 1.0;
        const float FILL_RADIUS = 160.0;
        const float OPEN_MARGIN = 0.5;
        const float LAND_NEAR = 1.5;
        const float LAND_FRONT = 0.5;
        float openThresh = storedC + OPEN_MARGIN / maxThrow;
        float openThreshB = storedCB + OPEN_MARGIN / maxThrow;
        float lightHug = 0.0;
        float surfHug = 0.0;
        float entRing = 0.0;
        float minEntRing = 1.0;
        for (int k = 0; k < 16; k++) {
            float ang = float(k & 7) * 0.785398163;
            float rad = (k < 8) ? FILL_RADIUS : FILL_RADIUS * 0.5;
            vec2 rt = clamp(puv + vec2(cos(ang), sin(ang)) * (rad * texel), 0.0, 1.0);
            ivec2 ri = clamp(ivec2(rt * vec2(dmSize)), ivec2(0), dmSize - ivec2(1));
            vec3 rsg = texelFetch(Sampler2, ri, 0).rgb;
            // light lands near the depth of the receiver. A block well in front is a wall in between, but a body there counts
            bool lands = (rsg.y >= 0.5 && rsg.x < throwN0 + LAND_NEAR / maxThrow)
                    || (rsg.x > throwN0 - LAND_FRONT / maxThrow && rsg.x < throwN0 + LAND_NEAR / maxThrow);
            if (rsg.y >= 0.5 && rsg.x <= 1.0 && rsg.x > openThresh && rsg.x < throwN0 + LAND_NEAR / maxThrow) {
                entRing = 1.0;
                minEntRing = min(minEntRing, rsg.x);
            }
            bool landsB = rsg.z > openThreshB && rsg.z <= 1.0
                    && rsg.z > throwN0 - LAND_FRONT / maxThrow && rsg.z < throwN0 + LAND_NEAR / maxThrow;
            lightHug += ((rsg.x > openThresh && rsg.x <= 1.0 && lands) || landsB) ? ((k < 8) ? 0.175 : 0.5) : 0.0;
            surfHug += ((rsg.y < 0.5 && rsg.x > openThresh && rsg.x <= 1.0
                        && rsg.x > throwN0 - LAND_FRONT / maxThrow && rsg.x < throwN0 + LAND_NEAR / maxThrow)
                        || landsB) ? ((k < 8) ? 0.175 : 0.5) : 0.0;
        }
        lightHug = min(lightHug, 1.0);
        bool fillGated = (throwN0 - storedCB) > 0.25 / maxThrow;
        float fillKeep = fillGated ? lightHug : 1.0;
        // more reach would smear shadows over far land. The nearer caster decides, so a block cuts no hole into a body's shadow
        float reachLeak = (entAnyG > 0.5 || entRing > 0.5)
                ? min(leakN, throwN0 - min(minStoredEnt, minEntRing)) : leakN;
        float reach = 1.0 - smoothstep(SHADOW_REACH / maxThrow, (SHADOW_REACH * 2.0) / maxThrow, reachLeak);
        const float CONTOUR_GAIN = 1.35;
        float entEdgeBump = smoothstep(0.15, 0.6, maxLit - minLit);
        bool secondLayerBlocks = blockBeyond <= 1.0 && blockBeyond > storedC + 0.5 / maxThrow
                && throwN0 > blockBeyond + 0.5 / maxThrow && confirmFrac < 0.06 && surfHug < 0.05;
        float shadowAlpha = (receiverIsEntity || secondLayerBlocks) ? 0.0
                : Flags.y * (1.0 - lit) * occCov * rim * ndlFade * reach * fillKeep
                  * mix(1.0, CONTOUR_GAIN, entEdgeBump);
        if (shadowAlpha < 0.002) {
            discard;
        }
        fragColor = vec4(0.0, 0.0, 0.0, shadowAlpha);
    } else {
        discard;
    }
}
