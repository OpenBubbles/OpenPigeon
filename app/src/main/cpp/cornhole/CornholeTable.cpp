#include "CornholeTable.h"

#include <Box2D/Box2D.h>
#include <algorithm>
#include <cmath>

namespace {

constexpr float TIME_STEP = 1.f / 120;

// Version 1 used made-up units for the board and gravity.
constexpr float CLASSIC_GRAVITY = 10.6f;

// Later versions simulate a regulation board in meters.
constexpr float GRAVITY = 9.80665f;
constexpr float INCH = 0.0254f;
constexpr float BOARD_FRONT = 324 * INCH;
constexpr float BOARD_LENGTH = 48 * INCH;
constexpr float BOARD_HALF_WIDTH = 12 * INCH;
constexpr float BOARD_RISE = 8.5f * INCH;
constexpr float BAG_RADIUS = 3 * INCH;
const float BOARD_RUN = std::sqrt(BOARD_LENGTH * BOARD_LENGTH - BOARD_RISE * BOARD_RISE);
const float HOLE_Z = BOARD_FRONT + BOARD_RUN * 39 / 48;

struct ClassicBag {
    b2Body* body;
    float y;
    int score;
};

struct BoardSupport {
    int contacts = 0;
    int overHole = 0;
    float first = 2;
};

float boardSurface(float z) {
    return 0.16f + 0.15f * (z - 5.4f);
}

float boardHeight(float z) {
    return 3.5f * INCH + BOARD_RISE * (z - BOARD_FRONT) / BOARD_RUN;
}

float toBoardUnits(float z) {
    return z < BOARD_FRONT ? 5.4f * z / BOARD_FRONT : 5.4f + (z - BOARD_FRONT) * 3.15f / BOARD_RUN;
}

float toMeters(float z) {
    return z < 5.4f ? z * BOARD_FRONT / 5.4f : BOARD_FRONT + (z - 5.4f) * BOARD_RUN / 3.15f;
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

void removeBag(ClassicBag& piece, int score) {
    piece.score = score;
    piece.body->SetLinearVelocity(b2Vec2_zero);
    piece.body->SetActive(false);
}

BoardSupport findBoardSupport(b2Vec2 p, float y, b2Vec2 delta, float dy) {
    BoardSupport support;
    for (int row = -2; row <= 2; ++row) for (int col = -2; col <= 2; ++col) {
        const float dx = (0.978148f * col + 0.207912f * row) * BAG_RADIUS * 0.43f;
        const float dz = (0.978148f * row - 0.207912f * col) * BAG_RADIUS * 0.43f;
        const float distance = y - boardHeight(p.y + dz);
        const float approach = delta.y * BOARD_RISE / BOARD_RUN - dy;
        if (approach > 0 && (distance < 0 || distance > approach)) {
            continue;
        }
        const float t = approach > 0 ? distance / approach : 0;
        const float x = p.x + dx + delta.x * t, z = p.y + dz + delta.y * t;
        if (std::abs(x) > BOARD_HALF_WIDTH || z < BOARD_FRONT || z > BOARD_FRONT + BOARD_RUN) {
            continue;
        }
        if (std::hypot(x, (z - HOLE_Z) * BOARD_LENGTH / BOARD_RUN) < BAG_RADIUS) {
            ++support.overHole;
        } else {
            ++support.contacts;
        }
        support.first = std::min(support.first, t);
    }
    return support;
}

b2Vec2 landingVelocity(float vx, float vy, float vz) {
    const float normal = (vz * BOARD_RISE - vy * BOARD_RUN) / BOARD_LENGTH;
    b2Vec2 tangent(vx, (vz * BOARD_RUN + vy * BOARD_RISE) / BOARD_LENGTH);
    const float speed = tangent.Normalize();
    tangent *= std::max(0.f, speed - 0.375f * normal);
    tangent.y *= BOARD_RUN / BOARD_LENGTH;
    return tangent;
}

void simulateClassicThrow(b2World& world, std::vector<ClassicBag>& bags, std::vector<float>& frames) {
    auto& bag = bags.back();
    bool airborne = true;
    bag.body->SetActive(false);
    auto velocity = bag.body->GetLinearVelocity();
    float vertical = 4.35f + 0.065f * velocity.y;
    for (int step = 0; step < 420; ++step) {
        bool moving = false;
        if (airborne) {
            auto pos = bag.body->GetPosition() + TIME_STEP * velocity;
            bag.body->SetTransform(pos, 0);
            vertical -= CLASSIC_GRAVITY * TIME_STEP;
            bag.y += vertical * TIME_STEP;
            if (vertical < 0 && bag.y <= boardSurface(pos.y) + 0.065f && pos.y >= 5.4f && pos.y <= 8.55f && std::abs(pos.x) <= 1.32f) {
                airborne = false;
                bag.body->SetActive(true);
                bag.body->SetLinearVelocity(0.29f * velocity);
                bag.score = 1;
            } else if (bag.y <= 0.04f) {
                airborne = false;
                removeBag(bag, -1);
            }
        }
        world.Step(TIME_STEP, 12, 6);
        for (auto& item : bags) {
            const auto p = item.body->GetPosition();
            if (item.score == 1) {
                item.y = boardSurface(p.y) + 0.065f;
                if (std::abs(p.x) > 1.32f || p.y < 5.4f || p.y > 8.55f) {
                    removeBag(item, -1);
                } else if (std::hypot(p.x, p.y - 7.65f) < 0.296f) {
                    removeBag(item, 3);
                } else {
                    auto v = item.body->GetLinearVelocity();
                    const float speed = v.Normalize();
                    if (speed > 4.8f * TIME_STEP) {
                        item.body->SetLinearVelocity((speed - 4.8f * TIME_STEP) * v);
                        moving = true;
                    } else {
                        item.body->SetLinearVelocity(b2Vec2_zero);
                    }
                }
            }
        }
        if (step % 2 == 0 || (!airborne && !moving)) {
            for (auto& item : bags) {
                const auto p = item.body->GetPosition();
                frames.insert(frames.end(), {p.x, p.y, item.y, float(item.score)});
            }
        }
        if (!airborne && !moving) {
            break;
        }
    }
}

void simulateThrow(b2World& world, const float* table, int size, float vx, float vz, std::vector<float>& frames, bool soft) {
    struct Bag { b2Body* body; float y, vy; int code; };
    std::vector<Bag> bags;
    for (int i = 0; i <= size; i += 3) {
        const bool fresh = i == size;
        const float x = fresh ? 0 : table[i] * BOARD_HALF_WIDTH / 1.32f;
        const float z = fresh ? 0 : toMeters(table[i + 1]);
        const int code = fresh ? 0 : int(table[i + 2]);
        auto body = createBody(world, x, z, BAG_RADIUS, soft ? 0.f : 0.24f);
        auto fixture = body->GetFixtureList();
        fixture->SetDensity(0.454f / (b2_pi * BAG_RADIUS * BAG_RADIUS));
        fixture->SetFriction(0.38f);
        body->ResetMassData();
        body->SetFixedRotation(true);
        body->SetActive(code == 1);
        bags.push_back({body, fresh ? 1.02f : boardHeight(z) + 0.022f, fresh ? 5.9f + 0.06f * vz : 0.f, code});
    }
    auto& bag = bags.back();
    const int stride = int(bags.size()) * 4;
    int contact = -1;
    float flight = 0.f;
    for (int step = 0; step < 480; ++step) {
        bool moving = false;
        if (bag.code == 0 && soft) {
            const auto start = bag.body->GetPosition();
            const auto delta = TIME_STEP * b2Vec2(vx, vz);
            const float dy = TIME_STEP * (bag.vy - 0.5f * GRAVITY * TIME_STEP);
            const BoardSupport hit = bag.vy < 0 ? findBoardSupport(start, bag.y - 0.022f, delta, dy) : BoardSupport{};
            if (hit.first <= 1) {
                flight = (step + hit.first) * TIME_STEP;
                bag.body->SetTransform(start + hit.first * delta, 0);
                bag.body->SetActive(true);
                bag.body->SetLinearVelocity(landingVelocity(vx, bag.vy - hit.first * TIME_STEP * GRAVITY, vz));
                bag.code = 1;
            } else {
                bag.body->SetTransform(start + delta, 0);
                bag.y += dy;
                bag.vy -= GRAVITY * TIME_STEP;
                if (bag.y <= 0.022f) {
                    bag.code = -1;
                } else {
                    moving = true;
                }
            }
        } else if (bag.code == 0) {
            auto p = bag.body->GetPosition() + TIME_STEP * b2Vec2(vx, vz);
            bag.body->SetTransform(p, 0);
            bag.vy -= GRAVITY * TIME_STEP;
            bag.y += bag.vy * TIME_STEP;
            const float surface = boardHeight(p.y) + 0.022f;
            const float rewind = bag.vy < 0 ? (surface - bag.y) / (vz * BOARD_RISE / BOARD_RUN - bag.vy) : -1.f;
            const float landing = p.y - vz * rewind;
            if (rewind >= 0 && rewind <= TIME_STEP && landing >= BOARD_FRONT && landing <= BOARD_FRONT + BOARD_RUN && std::abs(p.x - vx * rewind) <= BOARD_HALF_WIDTH) {
                bag.code = 1;
                bag.y = surface;
                bag.body->SetTransform({p.x - vx * rewind, landing}, 0);
                bag.body->SetActive(true);
                bag.body->SetLinearVelocity({0.31f * vx, 0.32f * (vz + bag.vy * BOARD_RISE / BOARD_RUN)});
            } else if (bag.y <= 0.022f) {
                bag.code = -1;
            } else {
                moving = true;
            }
        }
        const bool landing = soft && contact < 0 && bag.code == 1;
        if (contact < 0 && bag.code != 0) {
            contact = int(frames.size()) / stride;
            if (!landing) {
                flight = (step + 1) * TIME_STEP;
            }
        }
        if (!landing) {
            world.Step(TIME_STEP, 12, 6);
        }
        for (auto& item : bags) {
            auto p = item.body->GetPosition();
            auto v = item.body->GetLinearVelocity();
            if (item.code == 1) {
                item.y = boardHeight(p.y) + 0.022f;
                const float d = std::hypot(p.x, p.y - HOLE_Z);
                const auto support = soft ? findBoardSupport(p, item.y, b2Vec2_zero, 0) : BoardSupport{};
                const bool sunk = soft ? support.overHole >= 13 : d < BAG_RADIUS * 0.85f;
                const bool outside = std::abs(p.x) > BOARD_HALF_WIDTH || p.y < BOARD_FRONT || p.y > BOARD_FRONT + BOARD_RUN;
                if (outside || sunk || (soft && support.contacts < 13)) {
                    item.code = sunk ? 2 : -2;
                    item.vy = 0;
                    item.body->SetActive(false);
                    if (item.code == 2) {
                        v.Set(-5 * p.x, 5 * (HOLE_Z - p.y));
                    }
                } else if (soft) {
                    if (!landing && v.LengthSquared() > 0) {
                        v.y = v.y * BOARD_LENGTH / BOARD_RUN - GRAVITY * TIME_STEP * BOARD_RISE / BOARD_LENGTH;
                        const float speed = v.Normalize();
                        v *= std::max(0.f, speed - GRAVITY * TIME_STEP * 0.30f * BOARD_RUN / BOARD_LENGTH);
                        v.y *= BOARD_RUN / BOARD_LENGTH;
                        item.body->SetLinearVelocity(v);
                    }
                    if (v.LengthSquared() > 0) {
                        moving = true;
                    }
                } else {
                    const float speed = v.Normalize();
                    const float decel = GRAVITY * (0.30f * BOARD_RUN + BOARD_RISE * v.y) / BOARD_LENGTH;
                    if (speed > decel * TIME_STEP) {
                        item.body->SetLinearVelocity((speed - decel * TIME_STEP) * v);
                        moving = true;
                    } else {
                        item.body->SetLinearVelocity(b2Vec2_zero);
                    }
                }
            }
            if (std::abs(item.code) == 2) {
                item.vy -= GRAVITY * TIME_STEP;
                item.y += TIME_STEP * item.vy;
                item.body->SetTransform(p + TIME_STEP * v, 0);
                item.body->SetLinearVelocity(0.94f * v);
                if (item.y <= 0.022f) {
                    item.code = item.code == 2 ? 3 : -1;
                } else {
                    moving = true;
                }
            }
        }
        if (landing || step % 2 == 0 || !moving) {
            int i = 0;
            for (auto& item : bags) {
                const auto p = item.body->GetPosition();
                float x = p.x * 1.32f / BOARD_HALF_WIDTH, z = toBoardUnits(p.y);
                if (i < size && std::abs(x - table[i]) < 0.00001f && std::abs(z - table[i + 1]) < 0.00001f) {
                    x = table[i];
                    z = table[i + 1];
                }
                i += 3;
                float y = 0.04f;
                if (item.code == 1) {
                    y = boardSurface(z) + 0.065f;
                } else if (std::abs(item.code) == 2) {
                    const float base = std::max(BOARD_FRONT, std::min(p.y, BOARD_FRONT + BOARD_RUN));
                    const float remaining = std::max(0.f, std::min(1.f, (item.y - 0.022f) / boardHeight(base)));
                    y += (boardSurface(toBoardUnits(base)) + 0.025f) * remaining;
                }
                frames.insert(frames.end(), {x, z, y, float(item.code)});
            }
        }
        if (!moving) {
            break;
        }
    }
    const int end = (contact + 1) * stride - 4;
    if (contact <= 0 || end + 3 >= int(frames.size())) {
        return;
    }
    for (int i = 0; i < contact; ++i) {
        const int offset = (i + 1) * stride - 4;
        const float u = float(i) / contact;
        frames[offset] = frames[end] * u;
        frames[offset + 1] = frames[end + 1] * u;
        frames[offset + 2] = 0.78f + (frames[end + 2] - 0.78f) * u + 0.5f * GRAVITY * flight * flight * u * (1 - u);
    }
}

} // namespace

std::vector<float> CornholeTable::throwBag(
        const float* bags,
        int size,
        float velocityX,
        float velocityZ,
        int version
) {
    b2World world(b2Vec2(0, 0));
    std::vector<float> frames;

    if (version != 1) {
        simulateThrow(world, bags, size, velocityX, velocityZ, frames, version == 3);
        return frames;
    }

    std::vector<ClassicBag> pieces;

    for (int i = 0; i < size; i += 3) {
        auto body = createBody(world, bags[i], bags[i + 1], 0.195f, 0.18f);
        if (bags[i + 2] != 1) {
            body->SetActive(false);
        }
        pieces.push_back({body, boardSurface(bags[i + 1]) + 0.065f, int(bags[i + 2])});
    }

    auto body = createBody(world, 0, 0, 0.195f, 0.18f);
    body->SetLinearVelocity({velocityX, velocityZ});
    pieces.push_back({body, 0.78f, 0});
    simulateClassicThrow(world, pieces, frames);

    return frames;
}
