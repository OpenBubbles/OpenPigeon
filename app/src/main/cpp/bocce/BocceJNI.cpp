#include <jni.h>
#include <Box2D/Box2D.h>
#include <algorithm>
#include <cmath>
#include <vector>

void set_custom_slop(float32 slop);

namespace {
    // Runs at pool-table scale (ball radius 10) so bounces and slowdown match PoolBall/PoolTable.
    constexpr float SCALE = 10.0f / 0.19f;
    constexpr float WIDTH = 4.8f;
    constexpr float HEIGHT = 10.8f;
    constexpr int MAX_FRAMES = 480;
}

class BocceContacts : public b2ContactListener {
public:
    float hits[2 * (MAX_FRAMES + 1)] = {};
    int frame = 0;
    b2Body* thrown = nullptr;

    void BeginContact(b2Contact* contact) override {
        auto a = contact->GetFixtureA()->GetBody();
        auto b = contact->GetFixtureB()->GetBody();
        const bool rail = a->GetType() == b2_staticBody || b->GetType() == b2_staticBody;
        contact->SetRestitution(rail ? 0.75f : 1.0f);
        contact->SetFriction(!rail && (a == thrown || b == thrown) ? 0.0f : 0.5f);
        float& peak = hits[2*frame + int(rail)];
        peak = std::max(peak, (a->GetLinearVelocity() - b->GetLinearVelocity()).Length() / SCALE);
    }
};

// Returns x, y and spin for every ball, 60 frames a second. impacts gets the ball and rail hit speeds per frame.
extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_openbubbles_openpigeon_bocce_Bocce_roll(JNIEnv* env, jobject, jfloatArray start, jfloat vx, jfloat vy, jfloatArray impacts) {
    if (!start || !std::isfinite(vx) || !std::isfinite(vy) || vy >= 0 || vx*vx+vy*vy > 100) return nullptr;
    const int size = env->GetArrayLength(start);
    if (size < 2 || size > 18 || size % 2) return nullptr;
    float coords[18];
    env->GetFloatArrayRegion(start, 0, size, coords);
    set_custom_slop(b2_linearSlop);
    BocceContacts contacts;
    b2World world(b2Vec2(0, 0));
    world.SetContactListener(&contacts);
    b2BodyDef def;
    auto rail = world.CreateBody(&def);
    const b2Vec2 corners[] = {{0,0}, {WIDTH*SCALE,0}, {WIDTH*SCALE,HEIGHT*SCALE}, {0,HEIGHT*SCALE}};
    for (int i = 0; i < 4; ++i) {
        b2EdgeShape edge;
        edge.Set(corners[i], corners[(i+1)%4]);
        rail->CreateFixture(&edge, 0);
    }
    def.type = b2_dynamicBody;
    def.bullet = true;
    def.angularDamping = 0.5f;
    std::vector<b2Body*> balls;
    for (int i = 0; i < size; i += 2) {
        if (!(coords[i] > 0 && coords[i] < WIDTH && coords[i+1] > 0 && coords[i+1] < HEIGHT)) return nullptr;
        def.position.Set(coords[i]*SCALE, coords[i+1]*SCALE);
        auto body = world.CreateBody(&def);
        b2CircleShape ball;
        ball.m_radius = (i ? 0.19f : 0.128f) * SCALE;
        body->CreateFixture(&ball, 1.0f);
        balls.push_back(body);
    }
    contacts.thrown = balls.back();
    balls.back()->SetLinearVelocity(b2Vec2(vx*SCALE, vy*SCALE));
    std::vector<float> frames;
    frames.reserve(balls.size()*3*(MAX_FRAMES+1));
    auto record = [&] {
        for (auto body : balls) {
            frames.push_back(body->GetPosition().x/SCALE);
            frames.push_back(body->GetPosition().y/SCALE);
            frames.push_back(body->GetAngle());
        }
    };
    record();
    for (int step = 1; step <= MAX_FRAMES; ++step) {
        contacts.frame = step;
        world.Step(1.f / 60, 60, 60);
        bool rolling = false;
        for (auto body : balls) {
            // Same slowdown as PoolBall::step
            if (std::abs(body->GetAngularVelocity()) < 3.0f) body->SetAngularVelocity(body->GetAngularVelocity()*0.8f);
            auto v = body->GetLinearVelocity();
            const float speed = v.Length();
            if (speed <= 0) continue;
            const float next = (speed - 0.425f) * 0.99375f;
            if (next < 2.0f) {
                body->SetLinearVelocity(b2Vec2_zero);
            } else {
                body->SetLinearVelocity((next/speed)*v);
                rolling = true;
            }
        }
        record();
        if (!rolling) break;
    }
    if (impacts) env->SetFloatArrayRegion(impacts, 0, std::min<jsize>(2*(MAX_FRAMES+1), env->GetArrayLength(impacts)), contacts.hits);
    auto result = env->NewFloatArray(static_cast<jsize>(frames.size()));
    if (result) env->SetFloatArrayRegion(result, 0, static_cast<jsize>(frames.size()), frames.data());
    return result;
}
