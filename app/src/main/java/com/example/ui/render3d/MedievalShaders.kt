package com.example.ui.render3d

import android.opengl.GLES30
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer

object MedievalShaders {

    private const val TAG = "MedievalShaders"

    fun createFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(data)
                position(0)
            }

    fun createIntBuffer(data: IntArray): IntBuffer =
        ByteBuffer.allocateDirect(data.size * 4)
            .order(ByteOrder.nativeOrder())
            .asIntBuffer()
            .apply {
                put(data)
                position(0)
            }

    fun uploadStaticFloatBuffer(data: FloatArray, target: Int = GLES30.GL_ARRAY_BUFFER): Pair<Int, Int> {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        val buf = createFloatBuffer(data)
        GLES30.glBindBuffer(target, ids[0])
        GLES30.glBufferData(target, data.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(target, 0)
        return ids[0] to data.size
    }

    fun uploadStaticIndexBuffer(indices: IntArray): Pair<Int, Int> {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        val buf = createIntBuffer(indices)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ids[0])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        return ids[0] to indices.size
    }

    fun compileProgram(vertSrc: String, fragSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vertSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fragSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        val linkStatus = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, linkStatus, 0)
        if (linkStatus[0] == 0) {
            Log.e(TAG, "Program link error: ${GLES30.glGetProgramInfoLog(prog)}")
        }
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        return prog
    }

    fun deleteProgram(programId: Int) {
        if (programId != 0 && hasValidGlContext() && GLES30.glIsProgram(programId)) {
            GLES30.glDeleteProgram(programId)
        }
    }

    /** Creates a 1x1 transparent-black GL_TEXTURE_2D so sampler2D uniforms (e.g. uScarMap) never collide with unit 0. */
    fun createDummy2DTexture(): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val texId = ids[0]
        if (texId == 0) return 0
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        val px = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        px.put(0); px.put(0); px.put(0); px.put(0); px.position(0)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA, 1, 1, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, px)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return texId
    }

    fun deleteTexture(texId: Int) {
        if (texId != 0 && hasValidGlContext() && GLES30.glIsTexture(texId)) {
            GLES30.glDeleteTextures(1, intArrayOf(texId), 0)
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        val sh = GLES30.glCreateShader(type)
        GLES30.glShaderSource(sh, src)
        GLES30.glCompileShader(sh)
        val compiled = IntArray(1)
        GLES30.glGetShaderiv(sh, GLES30.GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            Log.e(TAG, "Shader compile error ($type): ${GLES30.glGetShaderInfoLog(sh)}")
        }
        return sh
    }

    private const val GLSL_SKY_COMMON = """
        const float PI = 3.14159265;

        float hash21(vec2 p) {
            p = fract(p * vec2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        float valueNoise(vec2 p) {
            vec2 i = floor(p);
            vec2 f = fract(p);
            vec2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + vec2(1.0, 0.0));
            float c = hash21(i + vec2(0.0, 1.0));
            float d = hash21(i + vec2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        float fbm2(vec2 p) {
            mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
            float v = 0.58 * valueNoise(p);
            v += 0.30 * valueNoise(rot * p * 2.05 + vec2(11.3, 6.7));
            return v;
        }

        float fbm3(vec2 p) {
            float v = 0.0;
            float amp = 0.5;
            mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
            for (int i = 0; i < 3; i++) {
                v += amp * valueNoise(p);
                p = rot * p * 2.04 + vec2(13.1, 7.7);
                amp *= 0.5;
            }
            return v;
        }

        float ridgedFbm3(vec2 p) {
            float v = 0.0;
            float amp = 0.54;
            mat2 rot = mat2(0.80, -0.60, 0.60, 0.80);
            for (int i = 0; i < 3; i++) {
                float n = 1.0 - abs(valueNoise(p) * 2.0 - 1.0);
                v += amp * n * n;
                p = rot * p * 2.12 + vec2(9.7, 5.3);
                amp *= 0.48;
            }
            return v;
        }

        vec3 acesToneMap(vec3 x) {
            const float a = 2.51;
            const float b = 0.03;
            const float c = 2.43;
            const float d = 0.59;
            const float e = 0.14;
            return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
        }
    """

    private const val GLSL_COMMON_FUNCTIONS = """
        $GLSL_SKY_COMMON

        vec3 computeFacetNormal(vec3 worldPos, vec3 smoothNorm) {
            vec3 dx = dFdx(worldPos);
            vec3 dy = dFdy(worldPos);
            vec3 c = cross(dx, dy);
            float lenSq = dot(c, c);
            if (lenSq < 1e-10) {
                return normalize(smoothNorm);
            }
            vec3 flatN = c * inversesqrt(lenSq);
            vec3 refN = normalize(smoothNorm);
            if (dot(flatN, refN) < 0.0) flatN = -flatN;
            return flatN;
        }

        vec3 perturbNormalFromPbr(vec3 worldPos, vec3 N, vec2 uv, vec2 nXY, float strength, float dist) {
            if (strength < 0.001 || dist > 1600.0 || dot(nXY, nXY) < 0.0004) return N;
            float fade = 1.0 - smoothstep(620.0, 1600.0, dist);
            float s = strength * fade;
            vec3 dp1 = dFdx(worldPos);
            vec3 dp2 = dFdy(worldPos);
            vec2 duv1 = dFdx(uv);
            vec2 duv2 = dFdy(uv);
            float det = duv1.x * duv2.y - duv1.y * duv2.x;
            if (abs(det) < 1e-7) return N;
            vec3 dp2perp = cross(dp2, N);
            vec3 dp1perp = cross(N, dp1);
            vec3 T = dp2perp * duv1.x + dp1perp * duv2.x;
            vec3 B = dp2perp * duv1.y + dp1perp * duv2.y;
            float invmax = max(dot(T, T), dot(B, B));
            if (invmax < 1e-8) return N;
            float invScale = inversesqrt(invmax);
            return normalize(N + (T * (nXY.x * s) + B * (nXY.y * s)) * invScale);
        }

        // Fast 2-step tangent-space parallax relief offset so castle stone, roofs, mail, lamellar & timber pop in 3D
        vec2 parallaxOffsetUv(vec3 worldPos, vec3 N, vec3 V, vec2 uv, float layerIdx, highp sampler2DArray texArray, float dist) {
            if (dist > 220.0) return uv;
            float depthScale = (abs(layerIdx - 2.0) < 0.5 || abs(layerIdx - 25.0) < 0.5) ? 0.014
                : ((abs(layerIdx - 8.0) < 0.5 || abs(layerIdx - 15.0) < 0.5) ? 0.011
                : ((abs(layerIdx - 4.0) < 0.5 || abs(layerIdx - 16.0) < 0.5 || abs(layerIdx - 5.0) < 0.5) ? 0.009 : 0.0));
            if (depthScale < 0.001) return uv;
            float fade = 1.0 - smoothstep(105.0, 220.0, dist);
            vec3 dp1 = dFdx(worldPos);
            vec3 dp2 = dFdy(worldPos);
            vec2 duv1 = dFdx(uv);
            vec2 duv2 = dFdy(uv);
            float det = duv1.x * duv2.y - duv1.y * duv2.x;
            if (abs(det) < 1e-7) return uv;
            vec3 dp2perp = cross(dp2, N);
            vec3 dp1perp = cross(N, dp1);
            vec3 T = dp2perp * duv1.x + dp1perp * duv2.x;
            vec3 B = dp2perp * duv1.y + dp1perp * duv2.y;
            float invmax = max(dot(T, T), dot(B, B));
            if (invmax < 1e-8) return uv;
            float invScale = inversesqrt(invmax);
            vec3 tDir = normalize(T * invScale);
            vec3 bDir = normalize(B * invScale);
            float ndotv = max(abs(dot(N, V)), 0.35);
            vec2 viewTan = clamp(vec2(dot(V, tDir), dot(V, bDir)) / ndotv, vec2(-1.6), vec2(1.6));
            float h0 = 1.0 - dot(texture(texArray, vec3(uv, layerIdx)).rgb, vec3(0.30, 0.59, 0.11));
            vec2 uv1 = uv - viewTan * (h0 * depthScale * 0.55 * fade);
            float h1 = 1.0 - dot(texture(texArray, vec3(uv1, layerIdx)).rgb, vec3(0.30, 0.59, 0.11));
            return uv - viewTan * ((h0 * 0.4 + h1 * 0.6) * depthScale * fade);
        }

        float sampleShadowPcfSoft(highp sampler2D shadowTex, vec4 lightSpacePos, float ndotl) {
            return 1.0;
        }

        vec3 pbrDirect(vec3 N, vec3 V, vec3 L, vec3 albedo, float metallic, float roughness, vec3 lightColor) {
            vec3 H = normalize(V + L);
            float NdotL = max(dot(N, L), 0.0);
            float NdotV = max(dot(N, V), 0.001);
            float NdotH = max(dot(N, H), 0.0);
            float VdotH = max(dot(V, H), 0.0);

            vec3 F0 = mix(vec3(0.04), albedo, metallic);
            vec3 F = F0 + (1.0 - F0) * pow(clamp(1.0 - VdotH, 0.0001, 1.0), 5.0);

            float r = clamp(roughness, 0.12, 1.0);
            float a = r * r;
            float a2 = a * a;
            float denom = NdotH * NdotH * (a2 - 1.0) + 1.0;
            float D = a2 / (PI * denom * denom + 0.0001);

            float k = (r + 1.0);
            k = (k * k) / 8.0;
            float G = (NdotV / (NdotV * (1.0 - k) + k)) * (NdotL / (NdotL * (1.0 - k) + k));

            vec3 spec = (D * G * F) / max(4.0 * NdotV * NdotL, 0.001);
            // Subtle secondary lobe on forged steel so armor catches natural daylight without chrome glare
            if (metallic > 0.35) {
                float r2 = max(r * 0.55, 0.14);
                float aC = r2 * r2;
                float aC2 = aC * aC;
                float denC = NdotH * NdotH * (aC2 - 1.0) + 1.0;
                float DC = aC2 / (PI * denC * denC + 0.0001);
                float edgeAniso = mix(1.0, 1.12, pow(clamp(1.0 - abs(N.y), 0.0001, 1.0), 2.0));
                spec += (DC * F) * (0.09 * metallic * edgeAniso);
            }
            vec3 kD = (1.0 - F) * (1.0 - metallic);
            float energyBoost = 1.0 + metallic * (r * r * 0.15);
            float fD90 = 0.5 + 2.0 * r * VdotH * VdotH;
            float lightScatter = 1.0 + (fD90 - 1.0) * pow(clamp(1.0 - NdotL, 0.0001, 1.0), 5.0);
            float viewScatter = 1.0 + (fD90 - 1.0) * pow(clamp(1.0 - NdotV, 0.0001, 1.0), 5.0);
            float retroDiff = mix(1.0, lightScatter * viewScatter, clamp((r - 0.35) * 0.90, 0.0, 0.45));
            return (kD * albedo * (retroDiff / PI) + spec * energyBoost) * lightColor * NdotL;
        }

        const int MAX_POINT_LIGHTS = 12;

        vec3 evalDynamicPointLights(
            vec3 worldPos,
            vec3 N,
            vec3 V,
            vec3 albedo,
            float metallic,
            float roughness,
            int lightCount,
            vec4 posRad[MAX_POINT_LIGHTS],
            vec4 colInt[MAX_POINT_LIGHTS]
        ) {
            vec3 sum = vec3(0.0);
            for (int i = 0; i < MAX_POINT_LIGHTS; i++) {
                if (i >= lightCount) break;
                vec3 toL = posRad[i].xyz - worldPos;
                float distSq = dot(toL, toL);
                float rad = max(posRad[i].w, 1.0);
                float radSq = rad * rad;
                if (distSq >= radSq) continue;
                float dist = sqrt(max(distSq, 0.0001));
                float att = clamp(1.0 - dist / rad, 0.0, 1.0);
                att = att * att * (3.0 - 2.0 * att);
                vec3 L = toL / dist;
                vec3 lCol = colInt[i].rgb * (colInt[i].w * att * 1.35);
                sum += pbrDirect(N, V, L, albedo, metallic, clamp(roughness, 0.14, 0.90), lCol);
            }
            return sum;
        }
    """

    private const val GLSL_PBR_OBJECT_SHADE = """
        vec3 gradeMedievalFilm(vec3 linearHdr) {
            // Clean faithful color output preserving crisp texture contrast and baked crevice depth (no bloom, no shadow wash)
            vec3 safeLin = max(linearHdr, vec3(0.0));
            vec3 mapped = safeLin / (vec3(1.0) + safeLin * 0.16);
            return pow(clamp(mapped, 0.0, 1.0), vec3(1.0 / 2.2));
        }

        vec3 shadeObjectPbr(
            vec3 worldPos,
            vec3 baseNorm,
            vec2 uv,
            vec3 vColor,
            float layerIdx,
            vec4 tint,
            vec4 fx,
            vec4 lightPos,
            vec3 camPos,
            vec3 sunDir,
            vec3 sunColor,
            vec3 ambientSky,
            vec3 ambientGround,
            vec3 fogColor,
            float fogDensity,
            highp sampler2DArray texArray,
            highp sampler2DArray pbrArray,
            highp sampler2D shadowMap,
            vec4 texSample,
            vec4 pbrSample,
            float flatAmount,
            int pointLightCount,
            vec4 pointLightPosRad[MAX_POINT_LIGHTS],
            vec4 pointLightCol[MAX_POINT_LIGHTS],
            float linearHdrOut,
            float uTimeVal,
            float rainWetness
        ) {
            vec3 fogLin = pow(max(fogColor, vec3(0.01)), vec3(2.2));
            float dist = length(camPos - worldPos);
            vec3 N = normalize(baseNorm);
            vec3 L = normalize(sunDir);

            bool isFoliage = (abs(layerIdx - 10.0) < 0.5 || abs(layerIdx - 12.0) < 0.5 || abs(layerIdx - 14.0) < 0.5);
            bool isPhotoLayer = (abs(layerIdx - 0.0) < 0.5 || abs(layerIdx - 1.0) < 0.5 || abs(layerIdx - 2.0) < 0.5 || abs(layerIdx - 5.0) < 0.5 || abs(layerIdx - 25.0) < 0.5);
            bool isColoredProc = (abs(layerIdx - 4.0) < 0.5 || abs(layerIdx - 7.0) < 0.5 || abs(layerIdx - 10.0) < 0.5 || abs(layerIdx - 14.0) < 0.5 || abs(layerIdx - 17.0) < 0.5 || abs(layerIdx - 18.0) < 0.5 || (layerIdx >= 19.5 && layerIdx <= 23.5));

            float tintFactor = (abs(layerIdx - 9.0) < 0.5) ? tint.a
                : ((layerIdx >= 19.5 && layerIdx <= 23.5) ? tint.a * 0.58
                : (abs(layerIdx - 16.0) < 0.5 ? tint.a * 0.16
                : (abs(layerIdx - 17.0) < 0.5 ? tint.a * 0.16
                : (abs(layerIdx - 4.0) < 0.5 ? tint.a * 0.10 : 0.0))));

            // Preserve full baked vertex crevice AO inside vColor/targetHue for crisp sculptural depth
            vec3 targetHue = mix(vColor, vColor * tint.rgb, tintFactor);
            vec3 baseSrgb;
            if (isPhotoLayer) {
                float vLum = dot(vColor, vec3(0.299, 0.587, 0.114));
                vec3 normTint = mix(vec3(1.0), vColor / max(vLum, 0.28), 0.18);
                float aoMod = mix(0.68, 1.05, clamp(vLum * 1.04, 0.0, 1.04));
                baseSrgb = texSample.rgb * normTint * aoMod;
                if (abs(layerIdx - 2.0) < 0.5) {
                    float stoneLum = dot(texSample.rgb, vec3(0.299, 0.587, 0.114));
                    baseSrgb *= mix(0.80, 1.08, smoothstep(0.16, 0.72, stoneLum));
                } else if (abs(layerIdx - 25.0) < 0.5) {
                    float tileLum = dot(texSample.rgb, vec3(0.299, 0.587, 0.114));
                    baseSrgb = mix(baseSrgb, baseSrgb * vec3(1.05, 0.90, 0.80), 0.34) * mix(0.80, 1.08, smoothstep(0.16, 0.72, tileLum));
                }
            } else if (isColoredProc) {
                // Crisp wood grain, saddle leather, wool weave & muted natural foliage with deep vertex AO
                float texLum = max(dot(texSample.rgb, vec3(0.299, 0.587, 0.114)), 0.14);
                vec3 texDetail = mix(vec3(1.0), texSample.rgb / texLum, 0.68);
                vec3 richBase = mix(targetHue, targetHue * texDetail * mix(0.60, 1.20, clamp(texLum, 0.0, 1.0)), 0.96);
                if (isFoliage) {
                    baseSrgb = mix(richBase, texSample.rgb * mix(vec3(0.92), targetHue, 0.44), 0.38);
                    float fLum = dot(baseSrgb, vec3(0.299, 0.587, 0.114));
                    baseSrgb = mix(vec3(fLum), baseSrgb, 0.56);
                    if (abs(layerIdx - 14.0) < 0.5) {
                        baseSrgb *= vec3(0.92, 0.94, 0.88);
                    } else if (abs(layerIdx - 10.0) < 0.5) {
                        baseSrgb *= vec3(0.98, 0.95, 0.82);
                    } else if (abs(layerIdx - 12.0) < 0.5) {
                        baseSrgb *= vec3(1.02, 0.94, 0.78);
                    }
                } else if (abs(layerIdx - 4.0) < 0.5) {
                    baseSrgb = richBase * vec3(0.97, 0.86, 0.73);
                } else if (abs(layerIdx - 17.0) < 0.5) {
                    baseSrgb = richBase * vec3(1.03, 0.90, 0.78);
                } else if (abs(layerIdx - 18.0) < 0.5) {
                    baseSrgb = richBase * vec3(0.90, 0.95, 1.05);
                } else {
                    baseSrgb = richBase;
                }
            } else {
                baseSrgb = texSample.rgb * targetHue;
                if (abs(layerIdx - 24.0) < 0.5) {
                    // Subtle natural horse coat dapple & flank grain texture (no fake sheen/gloss)
                    float coatVar = valueNoise(uv * 13.0);
                    float dapple = smoothstep(0.30, 0.74, valueNoise(uv * 26.0 + vec2(3.1, 1.7)));
                    baseSrgb *= mix(0.84, 1.12, coatVar) * mix(0.92, 1.08, dapple);
                } else if (abs(layerIdx - 3.0) < 0.5) {
                    baseSrgb *= vec3(0.98, 1.01, 1.06);
                } else if (abs(layerIdx - 19.0) < 0.5) {
                    baseSrgb *= vec3(1.10, 0.96, 0.74);
                }
            }

            // Subtle grounded battle wear
            float mudGrime = clamp(fx.z, 0.0, 1.0);
            float bloodStain = clamp(fx.w, 0.0, 1.0);
            if (!isFoliage && !isPhotoLayer && abs(layerIdx - 11.0) > 0.5) {
                float grimeMix = mudGrime * 0.24 * (1.0 - smoothstep(-0.25, 0.45, N.y));
                baseSrgb = mix(baseSrgb, vec3(0.26, 0.20, 0.13), grimeMix);
                if (bloodStain > 0.14) {
                    float bPatch = smoothstep(0.60, 0.84, valueNoise(uv * 5.0 + worldPos.xz * 0.06)) * bloodStain * 0.55;
                    baseSrgb = mix(baseSrgb, vec3(0.48, 0.07, 0.06), bPatch);
                }
            }

            vec3 albedo = pow(clamp(baseSrgb, 0.0, 1.0), vec3(2.2));

            // Pure shadowless matte sculptural form shading (no specular, no bloom, no clearcoat, no rim glow, no reflections)
            float ndotl = dot(N, L);
            float form = 0.76 + 0.24 * clamp(ndotl * 0.50 + 0.50, 0.0, 1.0);
            float hemi = mix(0.86, 1.06, clamp(N.y * 0.5 + 0.5, 0.0, 1.0));
            vec3 hdr = albedo * (form * hemi * 1.12);

            if (fx.x > 0.01) {
                hdr = mix(hdr, vec3(1.15, 0.36, 0.18), fx.x * 0.48);
            }
            if (fx.y > 0.01) {
                hdr = mix(hdr, tint.rgb * 0.90, fx.y * 0.32);
            }

            // Gentle aerial distance haze solely to separate foreground units from distant hills
            float fog = clamp(1.0 - exp(-pow(max(dist * fogDensity * 0.88, 0.0001), 1.24)), 0.0, 0.76);
            hdr = mix(hdr, fogLin, fog);

            return linearHdrOut > 0.5 ? max(hdr, vec3(0.0)) : gradeMedievalFilm(hdr);
        }
    """

    class SkyProgram {
        val programId: Int
        val uInvVpLoc: Int
        val uSunDirLoc: Int
        val uZenithColorLoc: Int
        val uHorizonColorLoc: Int
        val uTimeLoc: Int
        val uLinearHdrLoc: Int

        init {
            val vert = """
                #version 300 es
                precision highp float;
                layout(location = 0) in vec2 aNdc;
                out vec2 vNdc;
                void main() {
                    vNdc = aNdc;
                    gl_Position = vec4(aNdc, 0.9999, 1.0);
                }
            """.trimIndent()
            val frag = """
                #version 300 es
                precision highp float;
                in vec2 vNdc;
                uniform mat4 uInvVp;
                uniform vec3 uSunDir;
                uniform vec3 uZenithColor;
                uniform vec3 uHorizonColor;
                uniform float uTime;
                uniform float uLinearHdrOutput;
                out vec4 fragColor;
                $GLSL_SKY_COMMON
                void main() {
                    vec4 nearPt = uInvVp * vec4(vNdc, -1.0, 1.0);
                    vec4 farPt = uInvVp * vec4(vNdc, 1.0, 1.0);
                    vec3 ray = normalize(farPt.xyz / farPt.w - nearPt.xyz / nearPt.w);
                    vec3 sunDir = normalize(uSunDir);

                    vec3 zenithLin = pow(max(uZenithColor, vec3(0.01)), vec3(2.2));
                    vec3 horizonLin = pow(max(uHorizonColor, vec3(0.01)), vec3(2.2));

                    float elev = clamp(ray.y, 0.0001, 1.0);
                    vec3 deepZenith = zenithLin * vec3(0.92, 0.96, 1.04);
                    vec3 sky = mix(horizonLin, deepZenith, pow(elev, 0.52));

                    float sunDot = max(dot(ray, sunDir), 0.0);
                    float antiSunDot = max(dot(ray, -sunDir), 0.0);
                    float horizonBand = exp(-elev * 5.0);
                    vec3 sunGlow = vec3(1.0, 0.93, 0.80);
                    float sunHaloRing = exp(-pow(max(abs(sunDot - 0.927) * 28.0, 0.0001), 2.0)) * 0.03;
                    sky += sunGlow * (pow(max(sunDot, 0.0001), 4.0) * horizonBand * 0.22 + pow(max(sunDot, 0.0001), 7.0) * 0.14 + pow(max(sunDot, 0.0001), 54.0) * 0.32 + sunHaloRing);
                    sky += vec3(1.85, 1.62, 1.28) * smoothstep(0.9964, 0.9986, sunDot);

                    float lowSun = smoothstep(0.55, 0.08, sunDir.y);
                    float beltMask = exp(-pow(max((elev - 0.09) * 9.0, 0.0001), 2.0)) * pow(max(antiSunDot, 0.0001), 1.8) * lowSun;
                    sky += vec3(0.32, 0.20, 0.28) * beltMask * 0.18;

                    // Subtle twinkling multi-color starfield, Milky Way stardust band & cratered moon disc during twilight & night
                    float nightFactor = clamp(1.0 - dot(zenithLin, vec3(0.3, 0.6, 0.9)) * 4.5, 0.0, 1.0);
                    if (nightFactor > 0.05 && ray.y > 0.04) {
                        vec3 moonDir = normalize(vec3(-sunDir.x, max(abs(sunDir.y), 0.34), -sunDir.z));
                        float moonDot = max(dot(ray, moonDir), 0.0);
                        sky += vec3(0.45, 0.60, 0.88) * pow(max(moonDot, 0.0001), 14.0) * 0.34 * nightFactor;
                        float moonMask = smoothstep(0.9978, 0.9988, moonDot);
                        if (moonMask > 0.001) {
                            vec2 mUv = (ray.xz - moonDir.xz) * 14.0;
                            float mare = fbm2(mUv * 1.45 + vec2(2.3, 1.7));
                            vec3 moonCol = mix(vec3(0.68, 0.74, 0.86), vec3(1.18, 1.22, 1.28), smoothstep(0.32, 0.70, mare));
                            sky += moonCol * moonMask * 1.25 * nightFactor;
                        }

                        // Delicate diagonal Milky Way stardust band arching across the night dome
                        float mwCoord = (ray.x * 0.62 + ray.z * 0.54 - ray.y * 0.58);
                        float mwBand = exp(-mwCoord * mwCoord * 12.0) * smoothstep(0.08, 0.36, ray.y);
                        float mwDust = fbm3(ray.xz / max(ray.y + 0.35, 0.25) * 2.2 + vec2(3.1, -1.7));
                        sky += vec3(0.18, 0.24, 0.38) * mwBand * smoothstep(0.28, 0.78, mwDust) * nightFactor * 0.85;

                        // Multi-magnitude twinkling stars with subtle blue-white & amber stellar hues
                        vec2 sUv = ray.xz / max(ray.y + 0.25, 0.2) * 38.0;
                        vec2 sCell = floor(sUv);
                        float sHash = fract(sin(dot(sCell, vec2(127.1, 311.7))) * 43758.5453);
                        float sHue = fract(sin(dot(sCell, vec2(269.5, 183.3))) * 43758.5453);
                        vec3 starCol = mix(vec3(0.84, 0.92, 1.0), vec3(1.0, 0.90, 0.72), smoothstep(0.35, 0.95, sHue));
                        float twinkle = 0.52 + 0.48 * sin(uTime * (2.2 + sHue * 1.8) + sHash * 30.0);
                        float starMask = smoothstep(0.990, 0.9985, sHash) * smoothstep(0.05, 0.26, ray.y);
                        sky += starCol * starMask * twinkle * nightFactor * 1.35;

                        // Occasional silent shooting star meteor streaking gently across the night sky
                        float metPhase = fract(uTime * 0.085);
                        if (metPhase < 0.22 && ray.y > 0.16) {
                            float mCycle = floor(uTime * 0.085);
                            float mSeed = fract(sin(mCycle * 71.3) * 43758.5453);
                            float mt = metPhase / 0.22;
                            vec2 mStart = vec2((mSeed - 0.5) * 1.2, 0.58 + fract(mSeed * 7.1) * 0.24);
                            vec2 mDir = normalize(vec2(mSeed > 0.5 ? 1.0 : -1.0, -0.45));
                            vec2 mHead = mStart + mDir * (mt * 0.52);
                            vec2 mP = ray.xz / max(ray.y + 0.2, 0.2);
                            vec2 rel = mP - mHead;
                            float proj = dot(rel, -mDir);
                            float perp = abs(dot(rel, vec2(-mDir.y, mDir.x)));
                            float streak = smoothstep(0.008, 0.001, perp) * smoothstep(0.14, 0.0, proj) * step(-0.004, proj);
                            float fade = sin(mt * 3.14159);
                            sky += vec3(0.88, 0.94, 1.0) * streak * fade * nightFactor * 1.45;
                        }
                    }

                    // Lightweight soft cloud layer over clean matte horizon
                    if (ray.y > 0.015) {
                        vec2 cuv = (ray.xz / (ray.y + 0.22)) * 0.52 + vec2(uTime * 0.006, uTime * 0.002);
                        float density = fbm2(cuv);
                        float layerMask = smoothstep(0.42, 0.72, density) * smoothstep(0.02, 0.14, ray.y) * smoothstep(0.98, 0.28, ray.y);
                        vec3 cShadow = mix(horizonLin * 0.62, deepZenith * 0.56, 0.5);
                        vec3 cLit = mix(horizonLin * 1.02, vec3(0.98, 0.96, 0.92), 0.72);
                        float litGrad = smoothstep(0.42, 0.78, density);
                        sky = mix(sky, mix(cShadow, cLit, litGrad), layerMask * mix(0.62, 0.20, nightFactor));
                    }

                    // Clean 2-tier horizon silhouette band (minimal GPU cost)
                    if (ray.y < 0.13 && ray.y > -0.06) {
                        float azim = atan(ray.z, ray.x);
                        float farPeak = 0.028 + ridgedFbm3(vec2(azim * 2.5 + 1.2, 0.8)) * 0.088;
                        if (ray.y < farPeak) {
                            vec3 rockCol = mix(horizonLin * 0.66, zenithLin * 0.54, 0.42);
                            float snowCap = smoothstep(0.058, 0.095, ray.y) * (1.0 - nightFactor * 0.65);
                            rockCol = mix(rockCol, vec3(0.90, 0.92, 0.96), snowCap * 0.55);
                            rockCol = mix(rockCol, horizonLin, smoothstep(0.036, 0.0, ray.y) * 0.45);
                            sky = mix(sky, rockCol, 0.82);
                        }
                        if (ray.y < 0.065) {
                            float nearPeak = 0.008 + ridgedFbm3(vec2(azim * 4.4 - 2.1, 3.1)) * 0.044;
                            if (ray.y < nearPeak) {
                                vec3 pineTint = vec3(0.16, 0.24, 0.19) * (1.0 - nightFactor * 0.68);
                                vec3 ridgeCol = mix(horizonLin * 0.58, pineTint, 0.55);
                                sky = mix(sky, ridgeCol, 0.86);
                            }
                        }
                    }

                    sky += vec3(1.05, 0.88, 0.66) * pow(max(sunDot, 0.0001), 16.0) * 0.12 * (1.0 - nightFactor * 0.8);
                    if (uLinearHdrOutput > 0.5) {
                        fragColor = vec4(max(sky, vec3(0.0)), 1.0);
                    } else {
                        vec3 mapped = acesToneMap(sky * 0.94);
                        fragColor = vec4(pow(clamp(mapped, 0.0, 1.0), vec3(1.0 / 2.2)), 1.0);
                    }
                }
            """.trimIndent()
            programId = compileProgram(vert, frag)
            uInvVpLoc = GLES30.glGetUniformLocation(programId, "uInvVp")
            uSunDirLoc = GLES30.glGetUniformLocation(programId, "uSunDir")
            uZenithColorLoc = GLES30.glGetUniformLocation(programId, "uZenithColor")
            uHorizonColorLoc = GLES30.glGetUniformLocation(programId, "uHorizonColor")
            uTimeLoc = GLES30.glGetUniformLocation(programId, "uTime")
            uLinearHdrLoc = GLES30.glGetUniformLocation(programId, "uLinearHdrOutput")
        }
    }

    class ShadowInstancedProgram {
        val programId: Int
        val uLightVpLoc: Int
        val uTexArrayLoc: Int
        val uTimeLoc: Int

        init {
            val vert = """
                #version 300 es
                precision highp float;
                layout(location = 0) in vec3 aPos;
                layout(location = 2) in vec2 aUv;
                layout(location = 4) in float aMatLayer;
                layout(location = 5) in vec4 iM0;
                layout(location = 6) in vec4 iM1;
                layout(location = 7) in vec4 iM2;
                layout(location = 8) in vec4 iM3;
                layout(location = 10) in vec4 iFx;
                uniform mat4 uLightVp;
                uniform float uTime;
                out vec2 vUv;
                out float vMatLayer;
                void main() {
                    mat4 M = mat4(iM0, iM1, iM2, iM3);
                    vec3 lp = aPos;
                    if (abs(aMatLayer - 12.0) < 0.5) {
                        float gust = 0.70 + 0.30 * sin(uTime * 0.78 + iFx.z * 0.25 + iM3.x * 0.025 + iM3.z * 0.018);
                        float tipW = clamp(lp.y * 0.16, 0.0, 0.26);
                        float sx = sin(uTime * 2.25 + iFx.z + lp.x * 1.4) * gust * tipW;
                        float sz = cos(uTime * 1.75 + iFx.z * 1.3 + lp.z * 1.1) * gust * tipW * 0.62;
                        lp.x += sx;
                        lp.z += sz;
                        lp.y -= (abs(sx) + abs(sz)) * 0.14;
                    } else if (abs(aMatLayer - 10.0) < 0.5 || abs(aMatLayer - 14.0) < 0.5) {
                        float gust = 0.72 + 0.28 * sin(uTime * 0.68 + iFx.z * 0.2 + iM3.x * 0.016);
                        float swayW = clamp((lp.y - 1.5) * 0.036, 0.0, 0.20);
                        lp.x += sin(uTime * 1.35 + iFx.z) * gust * swayW;
                        lp.z += cos(uTime * 1.08 + iFx.z * 1.27) * gust * swayW * 0.58;
                    } else if (iFx.z < -10.0 && lp.y < -0.25) {
                        float phase = -iFx.z - 12.0;
                        float hang = clamp(-lp.y / 18.0, 0.0, 1.25);
                        float wave = sin(uTime * 3.1 - lp.y * 0.28 + phase) * 0.95
                                   + sin(uTime * 5.2 - lp.y * 0.55 + lp.x * 0.45 + phase * 1.4) * 0.35;
                        lp.z += wave * hang * hang;
                        lp.x += cos(uTime * 2.1 - lp.y * 0.22 + phase) * 0.28 * hang;
                    } else if (iFx.z < -0.5 && lp.x > 0.04) {
                        float phase = -iFx.z - 1.0;
                        float fly = clamp(lp.x * 0.95, 0.0, 1.25);
                        float wave = sin(uTime * 6.4 - lp.x * 5.0 + phase) * 0.095
                                   + sin(uTime * 10.2 - lp.x * 8.4 + lp.y * 2.2 + phase * 1.3) * 0.032;
                        lp.z += wave * fly;
                        lp.y += cos(uTime * 4.8 - lp.x * 4.2 + phase) * 0.025 * fly;
                    }
                    vUv = aUv;
                    vMatLayer = aMatLayer;
                    gl_Position = uLightVp * (M * vec4(lp, 1.0));
                }
            """.trimIndent()
            val frag = """
                #version 300 es
                precision highp float;
                precision highp sampler2DArray;
                in vec2 vUv;
                in float vMatLayer;
                uniform sampler2DArray uTexArray;
                void main() {
                    float layerIdx = floor(vMatLayer + 0.5);
                    if (abs(layerIdx - 13.0) < 0.5) discard;
                    if (abs(layerIdx - 12.0) < 0.5) {
                        if (texture(uTexArray, vec3(vUv, layerIdx)).a < 0.36) discard;
                    }
                }
            """.trimIndent()
            programId = compileProgram(vert, frag)
            uLightVpLoc = GLES30.glGetUniformLocation(programId, "uLightVp")
            uTexArrayLoc = GLES30.glGetUniformLocation(programId, "uTexArray")
            uTimeLoc = GLES30.glGetUniformLocation(programId, "uTime")
        }
    }

    class ShadowSkinnedProgram {
        val programId: Int
        val uLightVpLoc: Int
        val uModelLoc: Int
        val uJointMatsLoc: Int

        init {
            val vert = """
                #version 300 es
                precision highp float;
                layout(location = 0) in vec3 aPos;
                layout(location = 5) in vec4 aJoints;
                layout(location = 6) in vec4 aWeights;
                uniform mat4 uLightVp;
                uniform mat4 uModel;
                uniform mat4 uJointMats[24];
                void main() {
                    int j0 = clamp(int(aJoints.x + 0.5), 0, 23);
                    int j1 = clamp(int(aJoints.y + 0.5), 0, 23);
                    int j2 = clamp(int(aJoints.z + 0.5), 0, 23);
                    int j3 = clamp(int(aJoints.w + 0.5), 0, 23);
                    mat4 skinMat = uJointMats[j0] * aWeights.x
                                 + uJointMats[j1] * aWeights.y
                                 + uJointMats[j2] * aWeights.z
                                 + uJointMats[j3] * aWeights.w;
                    vec4 wp = uModel * (skinMat * vec4(aPos, 1.0));
                    gl_Position = uLightVp * wp;
                }
            """.trimIndent()
            val frag = """
                #version 300 es
                precision highp float;
                void main() {
                }
            """.trimIndent()
            programId = compileProgram(vert, frag)
            uLightVpLoc = GLES30.glGetUniformLocation(programId, "uLightVp")
            uModelLoc = GLES30.glGetUniformLocation(programId, "uModel")
            uJointMatsLoc = GLES30.glGetUniformLocation(programId, "uJointMats")
        }
    }

    class TerrainProgram {
        val programId: Int
        val uVpLoc: Int
        val uLightVpLoc: Int
        val uCamPosLoc: Int
        val uSunDirLoc: Int
        val uSunColorLoc: Int
        val uAmbientSkyLoc: Int
        val uAmbientGroundLoc: Int
        val uFogColorLoc: Int
        val uFogDensityLoc: Int
        val uUvScaleLoc: Int
        val uTimeLoc: Int
        val uWaterLevelLoc: Int
        val uTexArrayLoc: Int
        val uPbrArrayLoc: Int
        val uShadowMapLoc: Int
        val uScarMapLoc: Int
        val uArenaSizeLoc: Int
        val uHasScarMapLoc: Int
        val uRainWetnessLoc: Int
        val uLinearHdrLoc: Int
        val uPointLightCountLoc: Int
        val uPointLightPosRadLoc: Int
        val uPointLightColLoc: Int

        init {
            val vert = """
                #version 300 es
                precision highp float;
                layout(location = 0) in vec3 aPos;
                layout(location = 1) in vec3 aNorm;
                layout(location = 2) in vec3 aColor;
                layout(location = 3) in vec4 aSplat;

                uniform mat4 uVp;
                uniform mat4 uLightVp;

                out vec3 vWorldPos;
                out vec3 vNorm;
                out vec3 vColor;
                out vec4 vSplat;
                out vec4 vLightPos;

                void main() {
                    vWorldPos = aPos;
                    vNorm = aNorm;
                    vColor = aColor;
                    vSplat = aSplat;
                    vLightPos = uLightVp * vec4(aPos, 1.0);
                    gl_Position = uVp * vec4(aPos, 1.0);
                }
            """.trimIndent()

            val frag = """
                #version 300 es
                precision highp float;
                precision highp sampler2D;
                precision highp sampler2DArray;

                in vec3 vWorldPos;
                in vec3 vNorm;
                in vec3 vColor;
                in vec4 vSplat;
                in vec4 vLightPos;

                uniform vec3 uCamPos;
                uniform vec3 uSunDir;
                uniform vec3 uSunColor;
                uniform vec3 uAmbientSky;
                uniform vec3 uAmbientGround;
                uniform vec3 uFogColor;
                uniform float uFogDensity;
                uniform float uUvScale;
                uniform float uTime;
                uniform float uWaterLevel;
                uniform sampler2DArray uTexArray;
                uniform sampler2DArray uPbrArray;
                uniform sampler2D uShadowMap;
                uniform sampler2D uScarMap;
                uniform vec2 uArenaSize;
                uniform float uHasScarMap;
                uniform float uRainWetness;
                uniform float uLinearHdrOutput;
                uniform int uPointLightCount;
                uniform vec4 uPointLightPosRad[12];
                uniform vec4 uPointLightCol[12];

                out vec4 fragColor;

                $GLSL_COMMON_FUNCTIONS
                $GLSL_PBR_OBJECT_SHADE

                void main() {
                    vec3 fogLin = pow(max(uFogColor, vec3(0.01)), vec3(2.2));
                    float dist = length(uCamPos - vWorldPos);
                    vec3 V = normalize(uCamPos - vWorldPos);
                    vec3 L = normalize(uSunDir);

                    // Clean lightweight matte coastal/river water (zero heavy wave octaves, caustics, or reflections)
                    if (vWorldPos.y <= uWaterLevel + 0.35) {
                        float depth = max(uWaterLevel + 0.35 - vWorldPos.y, 0.0);
                        vec2 wp = vWorldPos.xz;
                        float w1 = sin(wp.x * 0.14 + wp.y * 0.08 + uTime * 1.1);
                        float w2 = cos(wp.x * 0.10 - wp.y * 0.16 - uTime * 1.3);
                        float swell = (w1 + w2) * 0.5;
                        vec3 shallowCol = pow(vec3(0.18, 0.37, 0.38), vec3(2.2));
                        vec3 deepCol    = pow(vec3(0.05, 0.14, 0.24), vec3(2.2));
                        vec3 waterCol   = mix(shallowCol, deepCol, smoothstep(0.0, 2.8, depth));
                        waterCol *= (0.94 + swell * 0.07);
                        float foam = smoothstep(0.46, 0.02, depth) * (0.42 + 0.22 * swell);
                        vec3 litWater = waterCol + vec3(0.68, 0.72, 0.74) * clamp(foam, 0.0, 0.65);
                        float fog = clamp(1.0 - exp(-pow(max(dist * uFogDensity, 0.0001), 1.24)), 0.0, 0.76);
                        litWater = mix(litWater, fogLin, fog);
                        fragColor = vec4(uLinearHdrOutput > 0.5 ? max(litWater, vec3(0.0)) : gradeMedievalFilm(litWater), 1.0);
                        return;
                    }

                    // Silky smooth photorealistic terrain normals with TRUE TRIPLANAR cliff rock projection
                    vec3 N = normalize(vNorm);
                    float steep = smoothstep(0.10, 0.40, 1.0 - clamp(N.y, 0.0, 1.0));

                    float wGrass = vSplat.x;
                    float wSoil = vSplat.y;
                    float wRock = vSplat.z + steep * 1.55;
                    float wSnow = vSplat.w;

                    vec4 scar = vec4(0.0);
                    if (uHasScarMap > 0.5) {
                        vec2 scarUv = clamp(vWorldPos.xz / max(uArenaSize, vec2(1.0)), vec2(0.0), vec2(1.0));
                        scar = texture(uScarMap, scarUv);
                    }
                    float scarMud = smoothstep(0.08, 0.68, scar.r);
                    float scarBlood = smoothstep(0.08, 0.60, scar.g);
                    float puddleMask = smoothstep(0.32, 0.78, scar.a)
                        * smoothstep(0.84, 0.96, N.y)
                        * (0.35 + 0.65 * clamp(uRainWetness, 0.0, 1.0))
                        * uHasScarMap;
                    wSoil += scarMud * 0.95;
                    wGrass *= (1.0 - steep * 0.90) * (1.0 - scarMud * 0.70);
                    wSoil *= (1.0 - steep * 0.50);

                    float sumW = max(wGrass + wSoil + wRock + wSnow, 0.001);
                    wGrass /= sumW; wSoil /= sumW; wRock /= sumW; wSnow /= sumW;

                    // Fast clean matte albedo sampling (no parallax or unused PBR normal-map lookups)
                    vec2 uvWarp = (vec2(valueNoise(vWorldPos.xz * 0.017), valueNoise(vWorldPos.xz * 0.017 + vec2(5.2, 1.3))) - 0.5) * 0.36;
                    vec2 uvNear = vWorldPos.xz * uUvScale + uvWarp;
                    vec2 uvMid  = mat2(0.80, -0.60, 0.60, 0.80) * (vWorldPos.xz * uUvScale * 0.34) + vec2(5.1, -3.4);
                    float farFade = smoothstep(220.0, 860.0, dist);
                    float midMix = 0.32 + farFade * 0.42;

                    vec3 tGrass = vec3(0.34, 0.46, 0.20);
                    vec3 tSoil  = vec3(0.48, 0.37, 0.24);
                    vec3 tRock  = vec3(0.44, 0.43, 0.41);
                    vec3 tSnow  = vec3(0.90, 0.92, 0.95);
                    if (wGrass > 0.02) {
                        tGrass = mix(texture(uTexArray, vec3(uvNear, 0.0)).rgb, texture(uTexArray, vec3(uvMid, 0.0)).rgb, midMix);
                    }
                    if (wSoil > 0.02) {
                        tSoil = mix(texture(uTexArray, vec3(uvNear, 1.0)).rgb, texture(uTexArray, vec3(uvMid, 1.0)).rgb, midMix);
                    }
                    if (wRock > 0.02) {
                        tRock = mix(texture(uTexArray, vec3(uvNear * 0.85, 5.0)).rgb, texture(uTexArray, vec3(uvMid, 5.0)).rgb, midMix);
                    }
                    if (wSnow > 0.02) {
                        tSnow = mix(texture(uTexArray, vec3(uvNear * 0.55, 6.0)).rgb, texture(uTexArray, vec3(uvMid * 0.72, 6.0)).rgb, midMix * 0.82);
                    }

                    float macro = fbm2(vWorldPos.xz * 0.014);
                    float microMottle = fbm2(vWorldPos.xz * 0.048 + vec2(3.7, -2.1));
                    float dryPatch = smoothstep(0.36, 0.74, macro * 0.80 + 0.20 * sin(vWorldPos.x * 0.019 + vWorldPos.z * 0.013));
                    float windWave = sin(vWorldPos.x * 0.042 + vWorldPos.z * 0.028 - uTime * 1.35 + macro * 4.0) * 0.5 + 0.5;
                    float cloudDapple = 1.0;

                    float vLum = dot(vColor, vec3(0.299, 0.587, 0.114));
                    vec3 biomeHue = mix(vec3(1.0), vColor / max(vLum, 0.30), 0.24);
                    // Tone down photographic meadow grass to natural muted olive, dry straw, and earth
                    float gRawLum = dot(tGrass, vec3(0.299, 0.587, 0.114));
                    vec3 mutedGrass = mix(vec3(gRawLum), tGrass, 0.48) * vec3(1.06, 0.96, 0.78);
                    vec3 lushGrass = mutedGrass * mix(vec3(0.92, 0.91, 0.84), vec3(1.04, 1.00, 0.88), microMottle);
                    lushGrass *= (0.97 + windWave * 0.04);
                    float flowerFade = 1.0 - smoothstep(110.0, 320.0, dist);
                    float meadowFleck = smoothstep(0.88, 0.98, valueNoise(vWorldPos.xz * 0.42)) * flowerFade;
                    float daisyFleck = smoothstep(0.92, 0.99, valueNoise(vWorldPos.xz * 0.64 + vec2(7.3, -4.1))) * (1.0 - smoothstep(95.0, 260.0, dist));
                    lushGrass = mix(lushGrass, vec3(0.76, 0.72, 0.54), meadowFleck * 0.08);
                    lushGrass = mix(lushGrass, vec3(0.82, 0.80, 0.75), daisyFleck * 0.06);
                    vec3 dryStrawGrass = mix(vec3(gRawLum), tGrass, 0.36) * vec3(1.12, 1.00, 0.74);
                    vec3 grassCol = mix(lushGrass, dryStrawGrass, 0.28 + dryPatch * 0.46) * mix(vec3(1.0), biomeHue, 0.28);
                    vec3 soilCol  = tSoil * mix(0.86, 1.06, macro * 0.64 + microMottle * 0.36) * mix(vec3(1.0), biomeHue, 0.18);
                    soilCol *= mix(0.92, 1.06, smoothstep(0.20, 0.82, valueNoise(vWorldPos.xz * 0.32)));
                    float rutVar = sin(vWorldPos.z * 0.55 + macro * 2.4) * 0.5 + 0.5;
                    soilCol *= mix(0.97, 1.03, rutVar);
                    float strataBand = 0.86 + 0.16 * sin(vWorldPos.y * 0.96 + macro * 3.4);
                    float cragDetail = mix(0.92, 1.06, valueNoise(vWorldPos.xz * 0.38 + vec2(vWorldPos.y * 0.45, -vWorldPos.y * 0.35)));
                    float cliffCrevice = 1.0;
                    vec3 rockCol  = tRock * 0.96 * strataBand * cragDetail * cliffCrevice;
                    float rockMoss = smoothstep(0.66, 0.90, N.y) * smoothstep(0.48, 0.82, microMottle) * (1.0 - vSplat.w);
                    rockCol = mix(rockCol, vec3(0.36, 0.37, 0.28), rockMoss * 0.18);
                    float isDesert = smoothstep(0.10, 0.26, vColor.r - vColor.b);
                    vec3 snowTint = mix(vec3(0.92, 0.78, 0.52), vec3(0.95, 0.98, 1.00), 1.0 - isDesert);
                    vec3 snowCol  = snowTint * mix(vec3(0.86), tSnow * 1.08, 0.52);
                    // Delicate wind ripples on desert sands
                    if (isDesert > 0.2 && wSnow > 0.1) {
                        float duneRip = sin(vWorldPos.x * 0.38 + vWorldPos.z * 0.24 + macro * 5.0) * 0.5 + 0.5;
                        snowCol *= (0.93 + duneRip * 0.12);
                    }

                    // Height-based splat blending for crisp grass-to-soil, rock-to-mud & snow-hollow transitions (zero mushy seams!)
                    float hGrass = dot(tGrass, vec3(0.30, 0.59, 0.11));
                    float hSoil  = dot(tSoil,  vec3(0.30, 0.59, 0.11));
                    float hRock  = dot(tRock,  vec3(0.30, 0.59, 0.11));
                    float hSnow  = dot(tSnow,  vec3(0.30, 0.59, 0.11));
                    float bG = (wGrass > 0.001) ? (wGrass + hGrass * 0.42) : -1.0;
                    float bS = (wSoil  > 0.001) ? (wSoil  + hSoil  * 0.36) : -1.0;
                    float bR = (wRock  > 0.001) ? (wRock  + hRock  * 0.48) : -1.0;
                    float bN = (wSnow  > 0.001) ? (wSnow  + hSnow  * 0.34) : -1.0;
                    float bMax = max(max(bG, bS), max(bR, bN)) - 0.18;
                    float hwG = max(bG - bMax, 0.0);
                    float hwS = max(bS - bMax, 0.0);
                    float hwR = max(bR - bMax, 0.0);
                    float hwN = max(bN - bMax, 0.0);
                    float hwSum = max(hwG + hwS + hwR + hwN, 0.001);
                    hwG /= hwSum; hwS /= hwSum; hwR /= hwSum; hwN /= hwSum;

                    vec3 baseSrgb = grassCol * hwG + soilCol * hwS + rockCol * hwR + snowCol * hwN;
                    baseSrgb = mix(baseSrgb, vec3(0.24, 0.18, 0.12), scarMud * 0.58);
                    baseSrgb = mix(baseSrgb, vec3(0.44, 0.08, 0.07), scarBlood * 0.52);

                    // Natural muted shoreline blend without wetness sheen or shadow rings
                    float shoreMoss = (1.0 - smoothstep(uWaterLevel + 0.85, uWaterLevel + 3.2, vWorldPos.y)) * smoothstep(0.45, 0.82, microMottle) * wGrass;
                    baseSrgb = mix(baseSrgb, baseSrgb * vec3(0.88, 0.91, 0.80), shoreMoss * 0.18);

                    vec3 albedo = pow(clamp(baseSrgb, 0.0, 1.0), vec3(2.2));
                    float ndotl = dot(N, L);
                    // Clean shadowless matte terrain depth (zero puddle gloss, ripples, sparkles, or point-light flash)
                    float form = 0.78 + 0.22 * clamp(ndotl * 0.50 + 0.50, 0.0, 1.0);
                    float hemi = mix(0.90, 1.05, clamp(N.y * 0.5 + 0.5, 0.0, 1.0));
                    vec3 hdr = albedo * (form * hemi * 1.10);

                    float fog = clamp(1.0 - exp(-pow(max(dist * uFogDensity * 0.88, 0.0001), 1.24)), 0.0, 0.76);
                    hdr = mix(hdr, fogLin, fog);

                    fragColor = vec4(uLinearHdrOutput > 0.5 ? max(hdr, vec3(0.0)) : gradeMedievalFilm(hdr), 1.0);
                }
            """.trimIndent()

            programId = compileProgram(vert, frag)
            uVpLoc = GLES30.glGetUniformLocation(programId, "uVp")
            uLightVpLoc = GLES30.glGetUniformLocation(programId, "uLightVp")
            uCamPosLoc = GLES30.glGetUniformLocation(programId, "uCamPos")
            uSunDirLoc = GLES30.glGetUniformLocation(programId, "uSunDir")
            uSunColorLoc = GLES30.glGetUniformLocation(programId, "uSunColor")
            uAmbientSkyLoc = GLES30.glGetUniformLocation(programId, "uAmbientSky")
            uAmbientGroundLoc = GLES30.glGetUniformLocation(programId, "uAmbientGround")
            uFogColorLoc = GLES30.glGetUniformLocation(programId, "uFogColor")
            uFogDensityLoc = GLES30.glGetUniformLocation(programId, "uFogDensity")
            uUvScaleLoc = GLES30.glGetUniformLocation(programId, "uUvScale")
            uTimeLoc = GLES30.glGetUniformLocation(programId, "uTime")
            uWaterLevelLoc = GLES30.glGetUniformLocation(programId, "uWaterLevel")
            uTexArrayLoc = GLES30.glGetUniformLocation(programId, "uTexArray")
            uPbrArrayLoc = GLES30.glGetUniformLocation(programId, "uPbrArray")
            uShadowMapLoc = GLES30.glGetUniformLocation(programId, "uShadowMap")
            uScarMapLoc = GLES30.glGetUniformLocation(programId, "uScarMap")
            uArenaSizeLoc = GLES30.glGetUniformLocation(programId, "uArenaSize")
            uHasScarMapLoc = GLES30.glGetUniformLocation(programId, "uHasScarMap")
            uRainWetnessLoc = GLES30.glGetUniformLocation(programId, "uRainWetness")
            uLinearHdrLoc = GLES30.glGetUniformLocation(programId, "uLinearHdrOutput")
            uPointLightCountLoc = GLES30.glGetUniformLocation(programId, "uPointLightCount")
            uPointLightPosRadLoc = GLES30.glGetUniformLocation(programId, "uPointLightPosRad")
            uPointLightColLoc = GLES30.glGetUniformLocation(programId, "uPointLightCol")
        }
    }

    class InstancedProgram {
        val programId: Int
        val uVpLoc: Int
        val uLightVpLoc: Int
        val uCamPosLoc: Int
        val uSunDirLoc: Int
        val uSunColorLoc: Int
        val uAmbientSkyLoc: Int
        val uAmbientGroundLoc: Int
        val uFogColorLoc: Int
        val uFogDensityLoc: Int
        val uTimeLoc: Int
        val uTexArrayLoc: Int
        val uPbrArrayLoc: Int
        val uShadowMapLoc: Int
        val uRainWetnessLoc: Int
        val uLinearHdrLoc: Int
        val uPointLightCountLoc: Int
        val uPointLightPosRadLoc: Int
        val uPointLightColLoc: Int

        init {
            val vert = """
                #version 300 es
                precision highp float;
                layout(location = 0) in vec3 aPos;
                layout(location = 1) in vec3 aNorm;
                layout(location = 2) in vec2 aUv;
                layout(location = 3) in vec3 aColor;
                layout(location = 4) in float aMatLayer;

                layout(location = 5) in vec4 iM0;
                layout(location = 6) in vec4 iM1;
                layout(location = 7) in vec4 iM2;
                layout(location = 8) in vec4 iM3;
                layout(location = 9) in vec4 iTint;
                layout(location = 10) in vec4 iFx;

                uniform mat4 uVp;
                uniform mat4 uLightVp;
                uniform vec3 uCamPos;
                uniform float uTime;

                out vec3 vWorldPos;
                out vec3 vNorm;
                out vec2 vUv;
                out vec3 vColor;
                out float vMatLayer;
                out vec4 vTint;
                out vec4 vFx;
                out vec4 vLightPos;

                void main() {
                    mat4 M = mat4(iM0, iM1, iM2, iM3);
                    vec3 lp = aPos;
                    if (abs(aMatLayer - 12.0) < 0.5) {
                        float gust = 0.70 + 0.30 * sin(uTime * 0.78 + iFx.z * 0.25 + iM3.x * 0.025 + iM3.z * 0.018);
                        float tipW = clamp(lp.y * 0.16, 0.0, 0.26);
                        float sx = sin(uTime * 2.25 + iFx.z + lp.x * 1.4) * gust * tipW;
                        float sz = cos(uTime * 1.75 + iFx.z * 1.3 + lp.z * 1.1) * gust * tipW * 0.62;
                        lp.x += sx;
                        lp.z += sz;
                        lp.y -= (abs(sx) + abs(sz)) * 0.14;
                    } else if (abs(aMatLayer - 10.0) < 0.5 || abs(aMatLayer - 14.0) < 0.5) {
                        float gust = 0.72 + 0.28 * sin(uTime * 0.68 + iFx.z * 0.2 + iM3.x * 0.016);
                        float swayW = clamp((lp.y - 1.5) * 0.036, 0.0, 0.20);
                        lp.x += sin(uTime * 1.35 + iFx.z) * gust * swayW;
                        lp.z += cos(uTime * 1.08 + iFx.z * 1.27) * gust * swayW * 0.58;
                    } else if (iFx.z < -10.0 && lp.y < -0.25) {
                        // Hanging siege banner cloth billow (crossbar & crest at y >= 0 remain anchored)
                        float phase = -iFx.z - 12.0;
                        float hang = clamp(-lp.y / 18.0, 0.0, 1.25);
                        float wave = sin(uTime * 3.1 - lp.y * 0.28 + phase) * 0.95
                                   + sin(uTime * 5.2 - lp.y * 0.55 + lp.x * 0.45 + phase * 1.4) * 0.35;
                        lp.z += wave * hang * hang;
                        lp.x += cos(uTime * 2.1 - lp.y * 0.22 + phase) * 0.28 * hang;
                    } else if (iFx.z < -0.5 && lp.x > 0.04) {
                        // Horizontal royal pennant traveling cloth ripple (pole at x <= 0 remains rigid)
                        float phase = -iFx.z - 1.0;
                        float fly = clamp(lp.x * 0.95, 0.0, 1.25);
                        float wave = sin(uTime * 6.4 - lp.x * 5.0 + phase) * 0.095
                                   + sin(uTime * 10.2 - lp.x * 8.4 + lp.y * 2.2 + phase * 1.3) * 0.032;
                        lp.z += wave * fly;
                        lp.y += cos(uTime * 4.8 - lp.x * 4.2 + phase) * 0.025 * fly;
                    } else if (abs(aMatLayer - 13.0) < 0.5) {
                        if (iFx.y < -3.5) {
                            // Flat horizontal SDF ground ring (AoE2:DE selection/team/hero/waypoint ring)
                            lp = vec3((aUv.x - 0.5) * 2.0, 0.0, (aUv.y - 0.5) * 2.0);
                        } else if (iFx.y < -2.5) {
                            // Tapered glowing arrow air-streak / slash ribbon along local +X
                            lp = vec3((aUv.x - 1.0) * 1.0, (aUv.y - 0.5) * 0.26, 0.0);
                        } else if (iFx.y < -1.5) {
                            lp = vec3((aUv.x - 0.5) * 0.07, (aUv.y - 0.5) * 2.1, 0.0);
                        } else if (iFx.y < -0.5) {
                            lp = vec3((aUv.x - 0.5) * 2.0, 0.0, (aUv.y - 0.5) * 2.0);
                        } else if (iFx.y > 0.5 && iFx.z > 4.5) {
                            // Keep procedural flame tongues & rising sparks tightly anchored over braziers/fires
                            lp.x += sin(uTime * 3.8 + iFx.z) * 0.04;
                        } else {
                            lp.x += sin(uTime * 1.1 + iFx.z + lp.y * 0.8) * 0.20;
                            lp.z += cos(uTime * 0.9 + iFx.z) * 0.12;
                        }
                    }
                    vec4 wp = M * vec4(lp, 1.0);
                    vWorldPos = wp.xyz;
                    vNorm = normalize(mat3(M) * aNorm);
                    vUv = aUv;
                    vColor = aColor;
                    vMatLayer = aMatLayer;
                    vTint = iTint;
                    vFx = iFx;
                    vLightPos = uLightVp * wp;
                    gl_Position = uVp * wp;
                }
            """.trimIndent()

            val frag = """
                #version 300 es
                precision highp float;
                precision highp sampler2D;
                precision highp sampler2DArray;

                in vec3 vWorldPos;
                in vec3 vNorm;
                in vec2 vUv;
                in vec3 vColor;
                in float vMatLayer;
                in vec4 vTint;
                in vec4 vFx;
                in vec4 vLightPos;

                uniform vec3 uCamPos;
                uniform vec3 uSunDir;
                uniform vec3 uSunColor;
                uniform vec3 uAmbientSky;
                uniform vec3 uAmbientGround;
                uniform vec3 uFogColor;
                uniform float uFogDensity;
                uniform float uTime;
                uniform sampler2DArray uTexArray;
                uniform sampler2DArray uPbrArray;
                uniform sampler2D uShadowMap;
                uniform float uLinearHdrOutput;
                uniform int uPointLightCount;
                uniform vec4 uPointLightPosRad[12];
                uniform vec4 uPointLightCol[12];
                uniform float uRainWetness;

                out vec4 fragColor;

                $GLSL_COMMON_FUNCTIONS
                $GLSL_PBR_OBJECT_SHADE

                void main() {
                    float layerIdx = floor(vMatLayer + 0.5);
                    vec4 texSample = texture(uTexArray, vec3(vUv, layerIdx));
                    vec3 fogLin = pow(max(uFogColor, vec3(0.01)), vec3(2.2));
                    float dist = length(uCamPos - vWorldPos);

                    if (abs(layerIdx - 13.0) < 0.5) {
                        if (vFx.y < -3.5) {
                            vec2 p = vUv * 2.0 - 1.0;
                            float r = length(p);
                            if (vFx.z > 3.5) {
                                // Procedural charred soot scorch decal with glowing pulsing ember cracks (breached gates / oil fire)
                                float n = valueNoise(p * 4.2 + vWorldPos.xz * 0.04);
                                float n2 = valueNoise(p * 9.5 - vWorldPos.xz * 0.07);
                                float edge = 1.0 - smoothstep(0.32, 0.96, r + (n - 0.5) * 0.28);
                                float crackMask = smoothstep(0.54, 0.84, n2) * (1.0 - smoothstep(0.18, 0.78, r));
                                float pulse = 0.72 + 0.28 * sin(uTime * 3.8 + n * 11.0);
                                float sootA = edge * clamp(vFx.w, 0.0, 0.92);
                                if (sootA < 0.02) discard;
                                vec3 sootCol = vec3(0.07, 0.055, 0.045);
                                vec3 coalCol = mix(vec3(0.95, 0.24, 0.04), vec3(1.0, 0.72, 0.20), n) * (1.15 * pulse);
                                vec3 outCol = mix(sootCol, coalCol, crackMask * 0.82);
                                fragColor = vec4(outCol, sootA);
                                return;
                            }
                            if (vFx.z > 2.5) {
                                // Soft flickering radial firelight ground glow pool illuminating sand, stone & grass beneath torches/fires
                                float flicker = 0.90 + 0.10 * sin(uTime * 8.2 + vWorldPos.x * 0.21 + vWorldPos.z * 0.17);
                                float glow = exp(-r * r * 4.2) * (1.0 - smoothstep(0.68, 1.0, r));
                                float glowA = glow * flicker * clamp(vFx.w, 0.0, 0.72);
                                if (glowA < 0.015) discard;
                                vec3 warmPool = mix(vTint.rgb, vec3(1.0, 0.88, 0.48), exp(-r * r * 9.0) * 0.55);
                                fragColor = vec4(warmPool, glowA);
                                return;
                            }
                            // Crisp anti-aliased SDF ground ring: vFx.z = 0 (team), 1 (hero double-ring), 2 (waypoint/rally)
                            float aa = max(fwidth(r), 0.028);
                            float ring = 0.0;
                            float fill = 0.0;
                            if (vFx.z > 1.5) {
                                float outer = 1.0 - smoothstep(0.055, 0.055 + aa, abs(r - 0.82));
                                float inner = 1.0 - smoothstep(0.045, 0.045 + aa, abs(r - 0.42));
                                ring = max(outer, inner * 0.85);
                                fill = (1.0 - smoothstep(0.0, 0.84, r)) * 0.12;
                            } else if (vFx.z > 0.5) {
                                float outer = 1.0 - smoothstep(0.075, 0.075 + aa, abs(r - 0.88));
                                float inner = 1.0 - smoothstep(0.05, 0.05 + aa, abs(r - 0.66));
                                ring = max(outer, inner * 0.78);
                                fill = (1.0 - smoothstep(0.0, 0.88, r)) * 0.16;
                            } else {
                                ring = 1.0 - smoothstep(0.085, 0.085 + aa, abs(r - 0.82));
                                fill = (1.0 - smoothstep(0.0, 0.82, r)) * 0.08;
                            }
                            float alpha = clamp((ring + fill) * clamp(vFx.w, 0.0, 1.0), 0.0, 0.96);
                            if (alpha < 0.02) discard;
                            vec3 ringCol = mix(vTint.rgb, vec3(1.0, 0.98, 0.92), ring * 0.24);
                            fragColor = vec4(ringCol, alpha);
                            return;
                        }
                        if (vFx.y < -2.5) {
                            // Tapered luminous arrow trail & weapon swing arc streak
                            float tailFade = smoothstep(0.0, 0.96, vUv.x);
                            float core = pow(clamp(1.0 - abs(vUv.y * 2.0 - 1.0), 0.0, 1.0), 1.35);
                            float streakA = tailFade * core * clamp(vFx.w, 0.0, 0.96);
                            if (streakA < 0.02) discard;
                            vec3 tCol = mix(vTint.rgb, vec3(1.0, 0.98, 0.90), 0.42 + core * 0.35);
                            fragColor = vec4(tCol, streakA);
                            return;
                        }
                        if (vFx.y < -1.5) {
                            float edge = 1.0 - abs(vUv.x * 2.0 - 1.0);
                            float tip = smoothstep(0.0, 0.20, vUv.y) * (1.0 - smoothstep(0.70, 1.0, vUv.y));
                            float rainA = edge * tip * clamp(vFx.w, 0.0, 0.36);
                            if (rainA < 0.015) discard;
                            fragColor = vec4(vec3(0.90, 0.94, 1.0), rainA);
                            return;
                        }
                        if (vFx.y < -0.5) {
                            discard;
                        }
                        if (vFx.y > 0.5 && vFx.z > 4.5) {
                            float fog = clamp(1.0 - exp(-pow(max(dist * uFogDensity, 0.0001), 1.24)), 0.0, 0.65);
                            if (vFx.z < 5.5) {
                                // Procedural flickering teardrop flame tongue with white-gold core -> amber -> scarlet tip
                                float y = clamp(vUv.y, 0.0, 1.0);
                                float x = vUv.x * 2.0 - 1.0;
                                float turb = valueNoise(vec2(x * 2.6 + vFx.w * 2.1, y * 4.2 - uTime * 5.6 + vFx.z * 0.7)) - 0.5;
                                float sway = sin(uTime * 7.8 + y * 5.4 + vFx.w * 6.0) * 0.18 * y;
                                float width = max(0.06, sin(pow(max(y, 0.0001), 0.62) * 3.14159) * 0.72 * (1.0 - y * 0.42));
                                float dx = abs(x - sway + turb * 0.42 * y) / width;
                                float mask = (1.0 - smoothstep(0.28, 1.0, dx)) * smoothstep(0.0, 0.16, y) * (1.0 - smoothstep(0.70, 1.0, y));
                                float flameA = clamp(mask * 1.18, 0.0, 0.96);
                                if (flameA < 0.03) discard;
                                float heat = clamp((1.0 - dx * 0.72) * (1.0 - y * 0.76), 0.0, 1.0);
                                vec3 scarlet = vec3(0.88, 0.14, 0.03);
                                vec3 amber = vec3(1.0, 0.52, 0.09);
                                vec3 hotCore = vec3(1.0, 0.95, 0.68);
                                vec3 fCol = mix(scarlet, amber, smoothstep(0.14, 0.58, heat));
                                fCol = mix(fCol, hotCore, smoothstep(0.56, 0.92, heat));
                                if (uLinearHdrOutput > 0.5) fCol *= mix(1.4, 2.9, heat);
                                fCol = mix(fCol, fogLin, fog * 0.35);
                                fragColor = vec4(fCol, flameA);
                                return;
                            } else {
                                // Incandescent radial pinpoint spark / rising ember with soft golden bloom halo
                                vec2 p = vUv * 2.0 - 1.0;
                                float r = length(p);
                                float core = exp(-r * r * 14.0);
                                float halo = exp(-r * r * 3.8) * 0.58;
                                float alpha = clamp((core + halo) * (1.0 - clamp(vFx.w, 0.0, 0.85)), 0.0, 0.98);
                                if (alpha < 0.025) discard;
                                vec3 eCol = mix(vTint.rgb, vec3(1.0, 0.96, 0.78), clamp(core * 1.1, 0.0, 1.0));
                                if (uLinearHdrOutput > 0.5) eCol *= (1.9 + core * 1.8);
                                eCol = mix(eCol, fogLin, fog * 0.25);
                                fragColor = vec4(eCol, alpha);
                                return;
                            }
                        }
                        float alpha = texSample.a * clamp(1.0 - vFx.w * 0.65, 0.18, 0.84);
                        if (alpha < 0.02) discard;
                        vec3 tintLin = pow(max(vTint.rgb, vec3(0.01)), vec3(2.2));
                        vec3 smokeBase = mix(pow(max(texSample.rgb, vec3(0.0001)), vec3(2.2)) * tintLin, fogLin, 0.22);
                        float fog = clamp(1.0 - exp(-pow(max(dist * uFogDensity, 0.0001), 1.24)), 0.0, 0.78);
                        vec3 col = mix(smokeBase * (0.70 + uAmbientSky * 0.62), fogLin, fog);
                        if (vFx.y > 0.05) {
                            col += tintLin * vFx.y * 3.4 * (1.0 - fog);
                        }
                        fragColor = vec4(uLinearHdrOutput > 0.5 ? max(col, vec3(0.0)) : gradeMedievalFilm(col), alpha);
                        return;
                    }

                    if (abs(layerIdx - 12.0) < 0.5 && texSample.a < 0.34) {
                        discard;
                    }

                    vec3 grassGradColor = (abs(layerIdx - 12.0) < 0.5)
                        ? vColor * mix(0.88, 1.04, clamp(vUv.y, 0.0, 1.0))
                        : vColor;
                    float flatAmt = 0.0;
                    vec2 pUv = vUv;
                    vec4 pTex = texSample;
                    vec4 pbrSample = vec4(0.85, 0.0, 0.5, 0.5);
                    vec3 srgb = shadeObjectPbr(
                        vWorldPos, vNorm, pUv, grassGradColor, layerIdx, vTint, vFx, vLightPos,
                        uCamPos, uSunDir, uSunColor, uAmbientSky, uAmbientGround, uFogColor, uFogDensity,
                        uTexArray, uPbrArray, uShadowMap, pTex, pbrSample, flatAmt,
                        uPointLightCount, uPointLightPosRad, uPointLightCol, uLinearHdrOutput,
                        uTime, uRainWetness
                    );
                    fragColor = vec4(srgb, 1.0);
                }
            """.trimIndent()

            programId = compileProgram(vert, frag)
            uVpLoc = GLES30.glGetUniformLocation(programId, "uVp")
            uLightVpLoc = GLES30.glGetUniformLocation(programId, "uLightVp")
            uCamPosLoc = GLES30.glGetUniformLocation(programId, "uCamPos")
            uSunDirLoc = GLES30.glGetUniformLocation(programId, "uSunDir")
            uSunColorLoc = GLES30.glGetUniformLocation(programId, "uSunColor")
            uAmbientSkyLoc = GLES30.glGetUniformLocation(programId, "uAmbientSky")
            uAmbientGroundLoc = GLES30.glGetUniformLocation(programId, "uAmbientGround")
            uFogColorLoc = GLES30.glGetUniformLocation(programId, "uFogColor")
            uFogDensityLoc = GLES30.glGetUniformLocation(programId, "uFogDensity")
            uTimeLoc = GLES30.glGetUniformLocation(programId, "uTime")
            uTexArrayLoc = GLES30.glGetUniformLocation(programId, "uTexArray")
            uPbrArrayLoc = GLES30.glGetUniformLocation(programId, "uPbrArray")
            uShadowMapLoc = GLES30.glGetUniformLocation(programId, "uShadowMap")
            uRainWetnessLoc = GLES30.glGetUniformLocation(programId, "uRainWetness")
            uLinearHdrLoc = GLES30.glGetUniformLocation(programId, "uLinearHdrOutput")
            uPointLightCountLoc = GLES30.glGetUniformLocation(programId, "uPointLightCount")
            uPointLightPosRadLoc = GLES30.glGetUniformLocation(programId, "uPointLightPosRad")
            uPointLightColLoc = GLES30.glGetUniformLocation(programId, "uPointLightCol")
        }
    }

    class SkinnedProgram {
        val programId: Int
        val uModelLoc: Int
        val uVpLoc: Int
        val uLightVpLoc: Int
        val uJointMatsLoc: Int
        val uTintLoc: Int
        val uFxLoc: Int
        val uCamPosLoc: Int
        val uSunDirLoc: Int
        val uSunColorLoc: Int
        val uAmbientSkyLoc: Int
        val uAmbientGroundLoc: Int
        val uFogColorLoc: Int
        val uFogDensityLoc: Int
        val uTexArrayLoc: Int
        val uPbrArrayLoc: Int
        val uShadowMapLoc: Int
        val uTimeLoc: Int
        val uRainWetnessLoc: Int
        val uLinearHdrLoc: Int
        val uPointLightCountLoc: Int
        val uPointLightPosRadLoc: Int
        val uPointLightColLoc: Int

        init {
            val vert = """
                #version 300 es
                precision highp float;
                layout(location = 0) in vec3 aPos;
                layout(location = 1) in vec3 aNorm;
                layout(location = 2) in vec2 aUv;
                layout(location = 3) in vec3 aColor;
                layout(location = 4) in float aMatLayer;
                layout(location = 5) in vec4 aJoints;
                layout(location = 6) in vec4 aWeights;

                uniform mat4 uModel;
                uniform mat4 uVp;
                uniform mat4 uLightVp;
                uniform mat4 uJointMats[24];

                out vec3 vWorldPos;
                out vec3 vNorm;
                out vec2 vUv;
                out vec3 vColor;
                out float vMatLayer;
                out vec4 vLightPos;

                void main() {
                    int j0 = clamp(int(aJoints.x + 0.5), 0, 23);
                    int j1 = clamp(int(aJoints.y + 0.5), 0, 23);
                    int j2 = clamp(int(aJoints.z + 0.5), 0, 23);
                    int j3 = clamp(int(aJoints.w + 0.5), 0, 23);
                    mat4 skinMat = uJointMats[j0] * aWeights.x
                                 + uJointMats[j1] * aWeights.y
                                 + uJointMats[j2] * aWeights.z
                                 + uJointMats[j3] * aWeights.w;

                    vec4 sp = skinMat * vec4(aPos, 1.0);
                    vec3 sn = mat3(skinMat) * aNorm;
                    vec4 wp = uModel * sp;
                    vWorldPos = wp.xyz;
                    vNorm = normalize(mat3(uModel) * sn);
                    vUv = aUv;
                    vColor = aColor;
                    vMatLayer = aMatLayer;
                    vLightPos = uLightVp * wp;
                    gl_Position = uVp * wp;
                }
            """.trimIndent()

            val frag = """
                #version 300 es
                precision highp float;
                precision highp sampler2D;
                precision highp sampler2DArray;

                in vec3 vWorldPos;
                in vec3 vNorm;
                in vec2 vUv;
                in vec3 vColor;
                in float vMatLayer;
                in vec4 vLightPos;

                uniform vec4 uTint;
                uniform vec4 uFx;
                uniform vec3 uCamPos;
                uniform vec3 uSunDir;
                uniform vec3 uSunColor;
                uniform vec3 uAmbientSky;
                uniform vec3 uAmbientGround;
                uniform vec3 uFogColor;
                uniform float uFogDensity;
                uniform sampler2DArray uTexArray;
                uniform sampler2DArray uPbrArray;
                uniform sampler2D uShadowMap;
                uniform float uTime;
                uniform float uRainWetness;
                uniform float uLinearHdrOutput;
                uniform int uPointLightCount;
                uniform vec4 uPointLightPosRad[12];
                uniform vec4 uPointLightCol[12];

                out vec4 fragColor;

                $GLSL_COMMON_FUNCTIONS
                $GLSL_PBR_OBJECT_SHADE

                void main() {
                    float layerIdx = floor(vMatLayer + 0.5);
                    vec2 pUvSk = vUv;
                    vec4 texSample = texture(uTexArray, vec3(pUvSk, layerIdx));
                    vec4 pbrSample = vec4(0.85, 0.0, 0.5, 0.5);
                    vec3 srgb = shadeObjectPbr(
                        vWorldPos, vNorm, pUvSk, vColor, layerIdx, uTint, uFx, vLightPos,
                        uCamPos, uSunDir, uSunColor, uAmbientSky, uAmbientGround, uFogColor, uFogDensity,
                        uTexArray, uPbrArray, uShadowMap, texSample, pbrSample, 0.0,
                        uPointLightCount, uPointLightPosRad, uPointLightCol, uLinearHdrOutput,
                        uTime, uRainWetness
                    );
                    fragColor = vec4(srgb, 1.0);
                }
            """.trimIndent()

            programId = compileProgram(vert, frag)
            uModelLoc = GLES30.glGetUniformLocation(programId, "uModel")
            uVpLoc = GLES30.glGetUniformLocation(programId, "uVp")
            uLightVpLoc = GLES30.glGetUniformLocation(programId, "uLightVp")
            uJointMatsLoc = GLES30.glGetUniformLocation(programId, "uJointMats")
            uTintLoc = GLES30.glGetUniformLocation(programId, "uTint")
            uFxLoc = GLES30.glGetUniformLocation(programId, "uFx")
            uCamPosLoc = GLES30.glGetUniformLocation(programId, "uCamPos")
            uSunDirLoc = GLES30.glGetUniformLocation(programId, "uSunDir")
            uSunColorLoc = GLES30.glGetUniformLocation(programId, "uSunColor")
            uAmbientSkyLoc = GLES30.glGetUniformLocation(programId, "uAmbientSky")
            uAmbientGroundLoc = GLES30.glGetUniformLocation(programId, "uAmbientGround")
            uFogColorLoc = GLES30.glGetUniformLocation(programId, "uFogColor")
            uFogDensityLoc = GLES30.glGetUniformLocation(programId, "uFogDensity")
            uTexArrayLoc = GLES30.glGetUniformLocation(programId, "uTexArray")
            uPbrArrayLoc = GLES30.glGetUniformLocation(programId, "uPbrArray")
            uShadowMapLoc = GLES30.glGetUniformLocation(programId, "uShadowMap")
            uTimeLoc = GLES30.glGetUniformLocation(programId, "uTime")
            uRainWetnessLoc = GLES30.glGetUniformLocation(programId, "uRainWetness")
            uLinearHdrLoc = GLES30.glGetUniformLocation(programId, "uLinearHdrOutput")
            uPointLightCountLoc = GLES30.glGetUniformLocation(programId, "uPointLightCount")
            uPointLightPosRadLoc = GLES30.glGetUniformLocation(programId, "uPointLightPosRad")
            uPointLightColLoc = GLES30.glGetUniformLocation(programId, "uPointLightCol")
        }
    }
}
