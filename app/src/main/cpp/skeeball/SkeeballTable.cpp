#include "SkeeballTable.h"

#include <Box2D/Box2D.h>
#include <algorithm>
#include <cmath>

namespace {

constexpr float TIME_STEP = 1.f / 120;
constexpr float GRAVITY = 10.6f;

float rampHeight(float z) {
    const float d = std::max(0.f, z - 3.3f);
    return 0.5f * d * d;
}

float bankHeight(float z) {
    return 0.12f + 0.86f * (z - 4.5f);
}

b2Body* createBody(b2World& world, float x, float z, float radius, float bounce) {
    b2BodyDef def;
    def.type = b2_dynamicBody;
    def.bullet = true;
    def.position.Set(x, z);
    auto body = world.CreateBody(&def);
    b2CircleShape shape;
    shape.m_radius = radius;
    body->CreateFixture(&shape, 1)->SetRestitution(bounce);
    return body;
}

float ringDistance(const b2Vec2& p, const float* target) {
    return std::hypot(p.x - target[0], (p.y - target[1]) * 1.319f);
}

void collectBall(b2Body* ball, const float* targets, std::vector<float>& frames) {
    const auto start = ball->GetPosition();
    const float* bowl = targets + 20;
    const float* rim = targets + 24;
    const float* cup = nullptr;
    for (int i = 0; i < 20; i += 4) {
        if (ringDistance(start, targets + i) <= targets[i + 2]) {
            cup = targets + i;
            break;
        }
    }
    const bool inside = ringDistance(start, bowl) <= bowl[2];
    const auto scored = cup ? cup : (inside ? bowl : rim);
    const float score = scored[3];
    frames.insert(frames.end(), {start.x, start.y, bankHeight(start.y) + 0.147f, 0.f});
    if (!cup && !inside && start.y < rim[1] && ringDistance(start, rim) >= rim[2]) {
        frames.back() = score;
        return;
    }
    auto velocity = ball->GetLinearVelocity();
    velocity.x *= 0.31f;
    velocity.y = -std::abs(velocity.y) * 0.14f;
    auto pos = start;
    const float side = start.x < 0 ? -1.f : 1.f;
    for (int tick = 0; tick < 145; ++tick) {
        if (cup) {
            pos.x += (cup[0] - pos.x) * 0.18f;
            pos.y += (cup[1] - pos.y) * 0.18f;
        } else {
            velocity.y -= TIME_STEP * 5.8f;
            velocity.x *= 0.98f;
            if (!inside && pos.y > bowl[1] && std::abs(pos.x) < bowl[2] + 0.06f) {
                velocity.x += side * TIME_STEP * 6.f;
            }
            pos += TIME_STEP * velocity;
            pos.x = std::max(-1.353f, std::min(pos.x, 1.353f));
            if (!inside) {
                const float dz = (pos.y - bowl[1]) * 1.319f;
                const float limit = bowl[2] + 0.064f;
                if (std::abs(dz) < limit && std::hypot(pos.x, dz) < limit) {
                    pos.x = side * std::sqrt(limit * limit - dz * dz);
                    velocity.x = side * 0.35f;
                }
            }
            if (pos.y < scored[1]) {
                const float d = ringDistance(pos, scored);
                const float bound = scored[2] - 0.147f;
                if (d > bound) {
                    pos.x *= bound / d;
                    pos.y = scored[1] + (pos.y - scored[1]) * bound / d;
                    velocity.x -= pos.x * TIME_STEP * 17.f;
                }
            }
        }
        const bool captured = cup ? tick >= 13 : (std::abs(pos.x) < 0.16f && pos.y < scored[1] - (scored[2] - 0.174f) / 1.319f);
        const bool done = captured || tick == 144;
        if (tick % 2 == 0 || done) {
            frames.insert(frames.end(), {pos.x, pos.y, bankHeight(pos.y) + 0.147f, done ? score : 0.f});
        }
        if (done) {
            return;
        }
    }
}

void bounceOffRings(b2Body* ball, float y, float vy, const float* targets, std::vector<float>& frames) {
    constexpr float slope = 1.319f, r = 0.147f, sub = TIME_STEP / 4;
    const auto origin = ball->GetPosition();
    const auto speed = ball->GetLinearVelocity();
    b2Vec2 p(origin.x, origin.y * slope), v(speed.x, speed.y * slope);
    float height = y - bankHeight(origin.y), up = vy - 0.86f * speed.y;
    const float* bowl = targets + 20;
    const float* rim = targets + 24;
    const float* cup = nullptr;
    bool landed = false;
    int sink = 0;
    auto distance = [&](const float* t) { return std::hypot(p.x - t[0], p.y - slope * t[1]); };
    for (int tick = 0; tick < 1680; ++tick) {
        int score = 0;
        if (cup) {
            p += 0.06f * (b2Vec2(cup[0], cup[1] * slope) - p);
            if (++sink >= 52) {
                score = int(cup[3]);
            }
        } else {
            if (landed) {
                v.y -= 7.1f * sub;
                v *= 0.999f;
            }
            up -= sub * GRAVITY;
            p += sub * v;
            height += sub * up;
            for (int pass = 0; pass < 4; ++pass) {
                bool contact = false;
                if (std::abs(p.x) > 1.5f - r) {
                    p.x = std::copysign(1.5f - r, p.x);
                    if (v.x * p.x > 0) {
                        v.x *= -0.56f;
                    }
                }
                if (p.y > 8.64f * slope) {
                    p.y = 8.64f * slope;
                    if (v.y > 0) {
                        v.y *= -0.42f;
                    }
                }
                for (int i = 0; i < 28; i += 4) {
                    const auto t = targets + i;
                    const float tube = i < 20 ? 0.03f : 0.05f;
                    const float center = i < 20 ? 0.075f : 0.11f;
                    const float dz = p.y - t[1] * slope;
                    if ((i == 24 && dz > 0) || height > center + tube + r) {
                        continue;
                    }
                    b2Vec2 normal(p.x - t[0], dz);
                    const float d = normal.Normalize();
                    const float side = d - t[2] - (i < 20 ? 0.037f : 0.03f);
                    const float dh = height - center;
                    const float gap = std::hypot(side, dh);
                    if (gap >= r + tube || gap < 0.00001f) {
                        continue;
                    }
                    normal *= side / gap;
                    const float ny = dh / gap;
                    contact = true;
                    const float penetration = r + tube - gap;
                    p += penetration * normal;
                    height += penetration * ny;
                    const float incoming = b2Dot(normal, v) + up * ny;
                    if (incoming < 0) {
                        const float impulse = -1.48f * incoming;
                        v += impulse * normal;
                        up += impulse * ny;
                        if (!landed) {
                            v *= 0.53f;
                            up *= 0.68f;
                            landed = true;
                        }
                        up = std::min(up, 1.55f);
                    }
                }
                if (!contact) {
                    break;
                }
            }
            if (height <= r + 0.02f) {
                for (int i = 0; i < 20; i += 4) {
                    if (distance(targets + i) < targets[i + 2]) {
                        cup = targets + i;
                        break;
                    }
                }
            }
            if (height <= r) {
                height = r;
                up = 0;
                if (!landed) {
                    v.x *= 0.32f;
                    v.y *= -0.14f;
                    landed = true;
                }
            }
            if (landed && !cup) {
                const auto t = distance(bowl) < bowl[2] ? bowl : rim;
                if (p.y < t[1] * slope && height <= r + 0.008f && std::abs(p.x) < 0.16f && distance(t) > t[2] - 0.20f) {
                    score = int(t[3]);
                }
                if (p.y < rim[1] * slope && height <= r + 0.004f && distance(rim) > rim[2] + 0.04f) {
                    score = 10;
                }
                if (p.y < t[1] * slope - t[2] * 0.60f) {
                    v.x -= sub * p.x * 4.f;
                } else if (v.LengthSquared() < 0.32f && std::abs(p.x) < 0.40f) {
                    v.x += std::copysign(4.25f * sub, p.x);
                }
            }
        }
        if (tick == 1679 && !score) {
            score = cup ? int(cup[3]) : distance(bowl) < bowl[2] ? 20 : 10;
        }
        if (tick % 8 == 0 || score) {
            const float z = p.y / slope;
            frames.insert(frames.end(), {p.x, z, bankHeight(z) + height, float(score)});
        }
        if (score) {
            break;
        }
    }
}

void simulateRoll(b2World& world, b2Body* ball, const float* targets, std::vector<float>& frames, int version) {
    const bool legacy = version == 1;
    b2BodyDef def;
    auto rails = world.CreateBody(&def);
    for (float x : {-1.5f, 1.5f}) {
        b2EdgeShape edge;
        edge.Set({x, -1}, {x, 9});
        auto f = rails->CreateFixture(&edge, 0);
        f->SetRestitution(0.64f);
        f->SetFriction(0.08f);
    }
    int phase = 0;
    float y = 0.147f, vy = 0.f;
    for (int step = 0; step < 600; ++step) {
        world.Step(TIME_STEP, 12, 6);
        const auto pos = ball->GetPosition();
        auto v = ball->GetLinearVelocity();
        int score = 0;
        if (phase == 0) {
            const float airTime = pos.y >= 4.5f && v.y > 0 ? std::min(TIME_STEP, (pos.y - 4.5f) / v.y) : 0.f;
            const float slope = std::max(0.f, std::min(pos.y, 4.5f) - 3.3f);
            y = rampHeight(pos.y) + 0.147f;
            v.y -= (TIME_STEP - airTime) * (0.18f + GRAVITY * slope);
            if (pos.y >= 4.5f) {
                phase = 1;
                v.y /= std::sqrt(1.f + 1.2f * 1.2f);
                vy = v.y * 1.2f - airTime * GRAVITY;
                ball->SetTransform({pos.x, 4.5f + v.y * airTime}, 0);
                y = rampHeight(4.5f) + 0.147f + vy * airTime;
            } else if (v.y <= 0) {
                score = -1;
            }
        } else if (phase == 1) {
            const float gap = y - bankHeight(pos.y - TIME_STEP * v.y) - 0.147f;
            vy -= TIME_STEP * GRAVITY;
            y += TIME_STEP * vy;
            if (version == 4 && (y <= bankHeight(pos.y) + 0.37f || pos.y >= 8.72f)) {
                bounceOffRings(ball, y, vy, targets, frames);
                return;
            }
            if (y <= bankHeight(pos.y) + 0.147f) {
                phase = 2;
                if (version == 3) {
                    const float depth = bankHeight(pos.y) + 0.147f - y;
                    const float rewind = TIME_STEP * depth / std::max(0.000001f, depth + std::max(0.f, gap));
                    ball->SetTransform(pos - rewind * v, 0);
                }
            }
        }
        if (version == 3 && (phase == 2 || pos.y >= 8.72f)) {
            if (pos.y >= 8.72f) {
                ball->SetTransform({pos.x, 8.72f}, 0);
            }
            collectBall(ball, targets, frames);
            return;
        }
        if (phase == 2) {
            y = bankHeight(pos.y) + 0.147f;
            for (int i = 0; i < 28; i += 4) {
                const float d = std::hypot(pos.x - targets[i], (pos.y - targets[i + 1]) * 1.319f);
                if (d < targets[i + 2]) {
                    score = int(targets[i + 3]);
                    break;
                }
            }
            if (vy != 0) {
                v.y = -0.22f * std::abs(v.y);
                v.x *= 0.58f;
                vy = 0;
            }
            if (!legacy && !score) {
                for (int i = 0; i < 28; i += 4) {
                    const float dz = pos.y - targets[i + 1], dx = pos.x - targets[i];
                    const float outer = i < 8 ? 0.51f : (0.61f + 0.09f * (8.24f - targets[i + 1]));
                    if (dz < -0.40f || dz > 0.35f || std::abs(dx) > outer || std::abs(dx) < targets[i + 2] * 0.65f) {
                        continue;
                    }
                    const float tilt = std::min(1.f, std::abs(dx) / outer);
                    v.x -= std::copysign(TIME_STEP * GRAVITY * tilt, dx);
                    if (v.x * dx > 0) {
                        v.x *= 0.87f;
                    }
                    v.y *= 0.985f;
                    y += 0.12f * tilt * tilt;
                    break;
                }
            }
            v.y -= TIME_STEP * 4.6f;
            if (pos.y < 4.55f) {
                score = -1;
            }
        }
        if (!legacy && pos.y > 8.72f && v.y > 0) {
            phase = 2;
            vy = 0;
            v.y *= -0.25f;
            y = bankHeight(8.72f) + 0.147f;
            ball->SetTransform({pos.x, 8.72f}, 0);
        }
        if ((legacy && pos.y > 8.72f) || step == 599) {
            score = -1;
        }
        ball->SetLinearVelocity(v);
        if (step % 2 == 0 || score != 0) {
            frames.insert(frames.end(), {pos.x, pos.y, y, float(score)});
        }
        if (score != 0) {
            break;
        }
    }
}

} // namespace

std::vector<float> SkeeballTable::rollBall(
        const float* rings,
        float velocityX,
        float velocityZ,
        int version
) {
    b2World world(b2Vec2(0, 0));
    std::vector<float> frames;

    auto ball = createBody(world, 0, 0, 0.147f, 0.34f);
    ball->SetLinearVelocity({velocityX, velocityZ});
    simulateRoll(world, ball, rings, frames, version);

    return frames;
}
