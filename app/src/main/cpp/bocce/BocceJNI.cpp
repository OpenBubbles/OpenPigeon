#include <jni.h>
#include <Box2D/Box2D.h>
#include <cmath>
#include <algorithm>
#include <vector>

class BocceContacts : public b2ContactListener {
public:
    float hits[722] = {};
    int frame = 0;

    void PostSolve(b2Contact* contact, const b2ContactImpulse* impulse) override {
        const bool rail = contact->GetFixtureA()->GetBody()->GetType() == b2_staticBody ||
                          contact->GetFixtureB()->GetBody()->GetType() == b2_staticBody;
        float& peak = hits[2*frame + int(rail)];
        for (int i = 0; i < impulse->count; ++i) peak = std::max(peak, impulse->normalImpulses[i]);
    }
};

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_openbubbles_openpigeon_bocce_Bocce_roll(JNIEnv* env, jobject, jfloatArray start, jfloat vx, jfloat vy, jfloatArray impacts) {
    if (!start || !std::isfinite(vx) || !std::isfinite(vy) || vy >= 0 || vx*vx+vy*vy > 225) return nullptr;
    const int size = env->GetArrayLength(start);
    if (size < 4 || size > 18 || size % 2) return nullptr;
    float coords[18];
    env->GetFloatArrayRegion(start, 0, size, coords);
    BocceContacts contacts;
    b2World world(b2Vec2(0, 0));
    if (impacts) world.SetContactListener(&contacts);
    b2BodyDef def;
    auto rail = world.CreateBody(&def);
    b2Vec2 corners[] = {{0,0}, {4.8f,0}, {4.8f,10.8f}, {0,10.8f}};
    for (int i = 0; i < 4; ++i) {
        b2EdgeShape edge;
        edge.Set(corners[i], corners[(i+1)%4]);
        auto fixture = rail->CreateFixture(&edge, 0);
        fixture->SetRestitution(0.48f);
        fixture->SetFriction(0.21f);
    }
    def.type = b2_dynamicBody;
    def.bullet = true;
    def.fixedRotation = true;
    std::vector<b2Body*> balls;
    for (int i = 0; i < size; i += 2) {
        if (!(coords[i] > 0 && coords[i] < 4.8f && coords[i+1] > 0 && coords[i+1] < 10.8f)) return nullptr;
        def.position.Set(coords[i],coords[i+1]);
        auto body = world.CreateBody(&def);
        b2CircleShape ball;
        ball.m_radius = i ? 0.19f : 0.128f;
        auto fixture = body->CreateFixture(&ball, i ? 1.0f : 1.35f);
        fixture->SetRestitution(0.62f);
        fixture->SetFriction(0.12f);
        balls.push_back(body);
    }
    balls.back()->SetLinearVelocity(b2Vec2(vx,vy));
    const float dt = 1.0f/120;
    std::vector<float> frames(coords,coords+size);
    frames.reserve(size*300);
    for (int step = 1; step <= 720; ++step) {
        contacts.frame = (step+1)/2;
        world.Step(dt, 10, 5);
        bool rolling = false;
        for (auto body : balls) {
            auto v = body->GetLinearVelocity();
            const float speed = v.Length();
            const float loss = dt*(3.1f + 0.085f*speed);
            if (speed > loss) {
                body->SetLinearVelocity(((speed-loss)/speed)*v);
                rolling = true;
            } else {
                body->SetLinearVelocity(b2Vec2_zero);
            }
        }
        if (!rolling || step % 2 == 0) {
            for (auto body : balls) {
                frames.push_back(body->GetPosition().x);
                frames.push_back(body->GetPosition().y);
            }
        }
        if (!rolling) break;
    }
    if (impacts) env->SetFloatArrayRegion(impacts,0,std::min<jsize>(722,env->GetArrayLength(impacts)),contacts.hits);
    auto result = env->NewFloatArray(static_cast<jsize>(frames.size()));
    if (result) env->SetFloatArrayRegion(result,0,static_cast<jsize>(frames.size()),frames.data());
    return result;
}
