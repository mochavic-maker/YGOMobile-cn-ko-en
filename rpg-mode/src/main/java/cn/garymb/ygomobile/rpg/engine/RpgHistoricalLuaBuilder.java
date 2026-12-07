package cn.garymb.ygomobile.rpg.engine;

import cn.garymb.ygomobile.rpg.model.OcgRuleSet;

/**
 * Generates the per-duel Lua preload script ({@code rpg_rule_override.lua}) injected into ocgcore
 * BEFORE {@code newCard} loads decks in RPG Mode.
 *
 * <p>Because ocgcore's {@code interpreter::load_card_script(code)} skips loading
 * {@code script/c<code>.lua} from {@code scripts.zip} whenever global table {@code _G["c<code>"]}
 * is already defined, defining pre-errata card tables here restores exact historical OCG card
 * effects (e.g., 1999 Crush Card Virus 3-turn draw destruction, 1999 pre-errata Sangan & Witch)
 * strictly inside RPG duels with ZERO pollution of {@code expansions/script/} or non-RPG duels.
 */
public final class RpgHistoricalLuaBuilder {
    private RpgHistoricalLuaBuilder() {}

    /**
     * Builds the complete Lua override script for the given historical OCG rule set and timeline date.
     */
    public static String buildScript(OcgRuleSet rule, String timelineDate) {
        String date = (timelineDate != null && !timelineDate.trim().isEmpty())
                ? timelineDate.trim()
                : "2000-12-31";
        StringBuilder lua = new StringBuilder(2048);
        lua.append("-- Auto-generated OCG Timeline RPG rule & pre-errata override: ")
                .append(rule != null ? rule.id : "default")
                .append(" @ ").append(date).append("\n");

        if (rule != null) {
            appendRuleEffects(lua, rule);
        }
        appendPreErrataCards(lua, date);
        return lua.toString();
    }

    private static void appendRuleEffects(StringBuilder lua, OcgRuleSet rule) {
        if (!rule.tributeSummonEnabled) {
            // 1999.02.04 公式ルール: Level 5+ monsters require 0 tributes to Normal Summon or Normal Set
            lua.append("local e1=Effect.GlobalEffect()\n");
            lua.append("e1:SetType(EFFECT_TYPE_FIELD)\n");
            lua.append("e1:SetCode(EFFECT_DECREASE_TRIBUTE)\n");
            lua.append("e1:SetProperty(EFFECT_FLAG_IGNORE_IMMUNE)\n");
            lua.append("e1:SetTargetRange(LOCATION_HAND,LOCATION_HAND)\n");
            lua.append("e1:SetValue(0x20002)\n");
            lua.append("Duel.RegisterEffect(e1,0)\n");

            lua.append("local e2=Effect.GlobalEffect()\n");
            lua.append("e2:SetType(EFFECT_TYPE_FIELD)\n");
            lua.append("e2:SetCode(EFFECT_DECREASE_TRIBUTE_SET)\n");
            lua.append("e2:SetProperty(EFFECT_FLAG_IGNORE_IMMUNE)\n");
            lua.append("e2:SetTargetRange(LOCATION_HAND,LOCATION_HAND)\n");
            lua.append("e2:SetValue(0x20002)\n");
            lua.append("Duel.RegisterEffect(e2,0)\n");
        }
        if (!rule.firstTurnDrawEnabled) {
            // 1999 Series 1 Official & Expert Rules: Turn 1 player does not draw in Draw Phase
            lua.append("local e3=Effect.GlobalEffect()\n");
            lua.append("e3:SetType(EFFECT_TYPE_FIELD)\n");
            lua.append("e3:SetProperty(EFFECT_FLAG_PLAYER_TARGET)\n");
            lua.append("e3:SetCode(EFFECT_DRAW_COUNT)\n");
            lua.append("e3:SetTargetRange(1,1)\n");
            lua.append("e3:SetCondition(function(e) return Duel.GetTurnCount()==1 end)\n");
            lua.append("e3:SetValue(0)\n");
            lua.append("Duel.RegisterEffect(e3,0)\n");
        }
        if (rule.deckOutCompareLp) {
            // 1999 Series 1 rules had no 6-card hand size limit in End Phase
            lua.append("local e4=Effect.GlobalEffect()\n");
            lua.append("e4:SetType(EFFECT_TYPE_FIELD)\n");
            lua.append("e4:SetProperty(EFFECT_FLAG_PLAYER_TARGET)\n");
            lua.append("e4:SetCode(EFFECT_HAND_LIMIT)\n");
            lua.append("e4:SetTargetRange(1,1)\n");
            lua.append("e4:SetValue(100)\n");
            lua.append("Duel.RegisterEffect(e4,0)\n");
        }
    }

    private static void appendPreErrataCards(StringBuilder lua, String date) {
        // 1) Crush Card Virus (57728570): 1999-07-08 original effect until 2015-01-01 errata
        if (date.compareTo("2015-01-01") < 0) {
            appendCrushCardVirus1999(lua);
        }
        // 2) Sangan (26202165): pre-2016-04-01 (and pre-1999-12-20 any-location trigger!)
        if (date.compareTo("2016-04-01") < 0) {
            boolean anyLocation = date.compareTo("1999-12-20") < 0;
            appendSanganPreErrata(lua, anyLocation);
        }
        // 3) Witch of the Black Forest (78010363): pre-2017-04-01 (and pre-1999-12-20 any-location trigger!)
        if (date.compareTo("2017-04-01") < 0) {
            boolean anyLocation = date.compareTo("1999-12-20") < 0;
            appendWitchPreErrata(lua, anyLocation);
        }
        // 4) Catapult Turtle (95727991): 2000-01-27 original (no Once Per Turn) until 2014-03-21 errata
        if (date.compareTo("2014-03-21") < 0) {
            appendCatapultTurtlePreErrata(lua);
        }
        // 5) Sinister Serpent (8131171): 2000-07-13 DM3 original (unlimited Standby Phase return, no banish) until 2015-01-01
        if (date.compareTo("2015-01-01") < 0) {
            appendSinisterSerpentPreErrata(lua);
        }
        // 6) Imperial Order (61740673): 2000-09-28 CA original (optional 700 LP upkeep only in controller's Standby Phase) until 2017-01-01
        if (date.compareTo("2017-01-01") < 0) {
            appendImperialOrderPreErrata(lua);
        }
        // 7) Ring of Destruction (83555666): 2000-12-07 DM4 original (any turn, any face-up monster, simultaneous damage, no LP cap) until 2015-01-01
        if (date.compareTo("2015-01-01") < 0) {
            appendRingOfDestructionPreErrata(lua);
        }
        // 8) Last Will (85602018):
        //    - 1999-12-16 ~ 2000-03-15 (EX original): unlimited triggers per turn whenever ANY monster
        //      (either player, any location) is sent to GY! Enables classic Cannon Soldier + Last Will loop.
        //    - 2000-03-16 ~ 2000-04-19 (Jump 2000 #16 ruling): own monster from any location, once per copy.
        //    - 2000-04-20+ (Valuable Book 2 / EX-R): own monster from field to own GY, once per copy (scripts.zip).
        if (date.compareTo("2000-04-20") < 0) {
            boolean unlimitedAnyMonster = date.compareTo("2000-03-16") < 0;
            appendLastWillPreErrata(lua, unlimitedAnyMonster);
        }
    }

    /**
     * 1999-07-08 Original OCG Crush Card Virus (死のデッキ破壊ウイルス):
     * Tribute 1 DARK monster with 1000 or less ATK; check opponent's monsters on field, hand,
     * and all cards opponent draws for 3 of opponent's turns, and destroy all monsters with 1500+ ATK.
     * Modeled verbatim on official YGOPro Virus architecture (c35027493.lua).
     */
    private static void appendCrushCardVirus1999(StringBuilder lua) {
        lua.append("\n-- Pre-2015 Original Crush Card Virus (57728570)\n");
        lua.append("c57728570={}\n");
        lua.append("c57728570.__index=c57728570\n");
        lua.append("if Card then setmetatable(c57728570,Card) end\n");
        lua.append("function c57728570.initial_effect(c)\n");
        lua.append("\tlocal e1=Effect.CreateEffect(c)\n");
        lua.append("\te1:SetCategory(CATEGORY_DESTROY)\n");
        lua.append("\te1:SetType(EFFECT_TYPE_ACTIVATE)\n");
        lua.append("\te1:SetCode(EVENT_FREE_CHAIN)\n");
        lua.append("\te1:SetHintTiming(0,TIMING_TOHAND+TIMINGS_CHECK_MONSTER)\n");
        lua.append("\te1:SetCost(c57728570.cost)\n");
        lua.append("\te1:SetTarget(c57728570.target)\n");
        lua.append("\te1:SetOperation(c57728570.activate)\n");
        lua.append("\tc:RegisterEffect(e1)\n");
        lua.append("end\n");
        lua.append("function c57728570.costfilter(c)\n");
        lua.append("\treturn c:IsAttribute(ATTRIBUTE_DARK) and c:IsAttackBelow(1000)\n");
        lua.append("end\n");
        lua.append("function c57728570.cost(e,tp,eg,ep,ev,re,r,rp,chk)\n");
        lua.append("\tif chk==0 then return Duel.CheckReleaseGroup(tp,c57728570.costfilter,1,nil) end\n");
        lua.append("\tlocal g=Duel.SelectReleaseGroup(tp,c57728570.costfilter,1,1,nil)\n");
        lua.append("\tDuel.Release(g,REASON_COST)\n");
        lua.append("end\n");
        lua.append("function c57728570.tgfilter(c)\n");
        lua.append("\treturn c:IsFaceup() and c:IsAttackAbove(1500)\n");
        lua.append("end\n");
        lua.append("function c57728570.target(e,tp,eg,ep,ev,re,r,rp,chk)\n");
        lua.append("\tif chk==0 then return true end\n");
        lua.append("\tlocal g=Duel.GetMatchingGroup(c57728570.tgfilter,tp,0,LOCATION_MZONE,nil)\n");
        lua.append("\tDuel.SetOperationInfo(0,CATEGORY_DESTROY,g,g:GetCount(),0,0)\n");
        lua.append("end\n");
        lua.append("function c57728570.filter(c)\n");
        lua.append("\treturn c:IsType(TYPE_MONSTER) and c:IsAttackAbove(1500)\n");
        lua.append("end\n");
        lua.append("function c57728570.activate(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\tlocal conf=Duel.GetFieldGroup(tp,0,LOCATION_MZONE+LOCATION_HAND)\n");
        lua.append("\tif conf:GetCount()>0 then\n");
        lua.append("\t\tDuel.ConfirmCards(tp,conf)\n");
        lua.append("\t\tlocal dg=conf:Filter(c57728570.filter,nil)\n");
        lua.append("\t\tDuel.Destroy(dg,REASON_EFFECT)\n");
        lua.append("\t\tDuel.ShuffleHand(1-tp)\n");
        lua.append("\tend\n");
        lua.append("\tlocal e1=Effect.CreateEffect(e:GetHandler())\n");
        lua.append("\te1:SetType(EFFECT_TYPE_FIELD+EFFECT_TYPE_CONTINUOUS)\n");
        lua.append("\te1:SetProperty(EFFECT_FLAG_DELAY)\n");
        lua.append("\te1:SetCode(EVENT_DRAW)\n");
        lua.append("\te1:SetOperation(c57728570.desop)\n");
        lua.append("\te1:SetReset(RESET_PHASE+PHASE_END+RESET_OPPO_TURN,3)\n");
        lua.append("\tDuel.RegisterEffect(e1,tp)\n");
        lua.append("\tlocal e2=Effect.CreateEffect(e:GetHandler())\n");
        lua.append("\te2:SetType(EFFECT_TYPE_FIELD+EFFECT_TYPE_CONTINUOUS)\n");
        lua.append("\te2:SetCode(EVENT_PHASE+PHASE_END)\n");
        lua.append("\te2:SetCountLimit(1)\n");
        lua.append("\te2:SetCondition(c57728570.turncon)\n");
        lua.append("\te2:SetOperation(c57728570.turnop)\n");
        lua.append("\te2:SetReset(RESET_PHASE+PHASE_END+RESET_OPPO_TURN,3)\n");
        lua.append("\tDuel.RegisterEffect(e2,tp)\n");
        lua.append("\te2:SetLabelObject(e1)\n");
        lua.append("\te:GetHandler():RegisterFlagEffect(1082946,RESET_PHASE+PHASE_END+RESET_OPPO_TURN,0,3)\n");
        lua.append("\tc57728570[e:GetHandler()]=e2\n");
        lua.append("end\n");
        lua.append("function c57728570.desop(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\tif ep==tp then return end\n");
        lua.append("\tlocal hg=eg:Filter(Card.IsLocation,nil,LOCATION_HAND)\n");
        lua.append("\tif hg:GetCount()==0 then return end\n");
        lua.append("\tDuel.ConfirmCards(1-ep,hg)\n");
        lua.append("\tlocal dg=hg:Filter(c57728570.filter,nil)\n");
        lua.append("\tDuel.Destroy(dg,REASON_EFFECT)\n");
        lua.append("\tDuel.ShuffleHand(ep)\n");
        lua.append("end\n");
        lua.append("function c57728570.turncon(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\treturn Duel.GetTurnPlayer()~=tp\n");
        lua.append("end\n");
        lua.append("function c57728570.turnop(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\tlocal ct=e:GetLabel()\n");
        lua.append("\tct=ct+1\n");
        lua.append("\te:SetLabel(ct)\n");
        lua.append("\te:GetHandler():SetTurnCounter(ct)\n");
        lua.append("\tif ct==3 then\n");
        lua.append("\t\te:GetLabelObject():Reset()\n");
        lua.append("\t\te:GetOwner():ResetFlagEffect(1082946)\n");
        lua.append("\tend\n");
        lua.append("end\n");
    }

    /**
     * Pre-2016 Sangan (26202165): no HOPT, no activation lock on searched card;
     * when {@code anyLocation == true} (1999-11-18 ~ 1999-12-19), triggers from ANY zone to GY!
     */
    private static void appendSanganPreErrata(StringBuilder lua, boolean anyLocation) {
        lua.append("\n-- Pre-Errata Sangan (26202165, anyLocation=").append(anyLocation).append(")\n");
        lua.append("c26202165={}\n");
        lua.append("c26202165.__index=c26202165\n");
        lua.append("if Card then setmetatable(c26202165,Card) end\n");
        lua.append("function c26202165.initial_effect(c)\n");
        lua.append("\tlocal e1=Effect.CreateEffect(c)\n");
        lua.append("\te1:SetDescription(aux.Stringid(26202165,0))\n");
        lua.append("\te1:SetCategory(CATEGORY_TOHAND+CATEGORY_SEARCH)\n");
        lua.append("\te1:SetType(EFFECT_TYPE_SINGLE+EFFECT_TYPE_TRIGGER_F)\n");
        lua.append("\te1:SetCode(EVENT_TO_GRAVE)\n");
        if (!anyLocation) {
            lua.append("\te1:SetCondition(c26202165.condition)\n");
        }
        lua.append("\te1:SetTarget(c26202165.target)\n");
        lua.append("\te1:SetOperation(c26202165.operation)\n");
        lua.append("\tc:RegisterEffect(e1)\n");
        lua.append("end\n");
        if (!anyLocation) {
            lua.append("function c26202165.condition(e,tp,eg,ep,ev,re,r,rp)\n");
            lua.append("\treturn e:GetHandler():IsPreviousLocation(LOCATION_ONFIELD)\n");
            lua.append("end\n");
        }
        lua.append("function c26202165.target(e,tp,eg,ep,ev,re,r,rp,chk)\n");
        lua.append("\tif chk==0 then return true end\n");
        lua.append("\tDuel.SetOperationInfo(0,CATEGORY_TOHAND,nil,1,tp,LOCATION_DECK)\n");
        lua.append("end\n");
        lua.append("function c26202165.filter(c)\n");
        lua.append("\treturn c:IsAttackBelow(1500) and c:IsType(TYPE_MONSTER) and c:IsAbleToHand()\n");
        lua.append("end\n");
        lua.append("function c26202165.operation(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\tDuel.Hint(HINT_SELECTMSG,tp,HINTMSG_ATOHAND)\n");
        lua.append("\tlocal g=Duel.SelectMatchingCard(tp,c26202165.filter,tp,LOCATION_DECK,0,1,1,nil)\n");
        lua.append("\tif g:GetCount()>0 then\n");
        lua.append("\t\tDuel.SendtoHand(g,nil,REASON_EFFECT)\n");
        lua.append("\t\tDuel.ConfirmCards(1-tp,g)\n");
        lua.append("\tend\n");
        lua.append("end\n");
    }

    /**
     * Pre-2017 Witch of the Black Forest (78010363): no HOPT, no activation lock on searched card;
     * when {@code anyLocation == true} (1999-11-18 ~ 1999-12-19), triggers from ANY zone to GY!
     */
    private static void appendWitchPreErrata(StringBuilder lua, boolean anyLocation) {
        lua.append("\n-- Pre-Errata Witch of the Black Forest (78010363, anyLocation=").append(anyLocation).append(")\n");
        lua.append("c78010363={}\n");
        lua.append("c78010363.__index=c78010363\n");
        lua.append("if Card then setmetatable(c78010363,Card) end\n");
        lua.append("function c78010363.initial_effect(c)\n");
        lua.append("\tlocal e1=Effect.CreateEffect(c)\n");
        lua.append("\te1:SetDescription(aux.Stringid(78010363,0))\n");
        lua.append("\te1:SetCategory(CATEGORY_TOHAND+CATEGORY_SEARCH)\n");
        lua.append("\te1:SetType(EFFECT_TYPE_SINGLE+EFFECT_TYPE_TRIGGER_F)\n");
        lua.append("\te1:SetCode(EVENT_TO_GRAVE)\n");
        if (!anyLocation) {
            lua.append("\te1:SetCondition(c78010363.condition)\n");
        }
        lua.append("\te1:SetTarget(c78010363.target)\n");
        lua.append("\te1:SetOperation(c78010363.operation)\n");
        lua.append("\tc:RegisterEffect(e1)\n");
        lua.append("end\n");
        if (!anyLocation) {
            lua.append("function c78010363.condition(e,tp,eg,ep,ev,re,r,rp)\n");
            lua.append("\treturn e:GetHandler():IsPreviousLocation(LOCATION_ONFIELD)\n");
            lua.append("end\n");
        }
        lua.append("function c78010363.target(e,tp,eg,ep,ev,re,r,rp,chk)\n");
        lua.append("\tif chk==0 then return true end\n");
        lua.append("\tDuel.SetOperationInfo(0,CATEGORY_TOHAND,nil,1,tp,LOCATION_DECK)\n");
        lua.append("end\n");
        lua.append("function c78010363.filter(c)\n");
        lua.append("\treturn c:IsDefenseBelow(1500) and c:IsType(TYPE_MONSTER) and c:IsAbleToHand()\n");
        lua.append("end\n");
        lua.append("function c78010363.operation(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\tDuel.Hint(HINT_SELECTMSG,tp,HINTMSG_ATOHAND)\n");
        lua.append("\tlocal g=Duel.SelectMatchingCard(tp,c78010363.filter,tp,LOCATION_DECK,0,1,1,nil)\n");
        lua.append("\tif g:GetCount()>0 then\n");
        lua.append("\t\tDuel.SendtoHand(g,nil,REASON_EFFECT)\n");
        lua.append("\t\tDuel.ConfirmCards(1-tp,g)\n");
        lua.append("\tend\n");
        lua.append("end\n");
    }

    /**
     * Pre-2014-03-21 Catapult Turtle (95727991): no once-per-turn restriction.
     */
    private static void appendCatapultTurtlePreErrata(StringBuilder lua) {
        lua.append("\n-- Pre-2014 Original Catapult Turtle (95727991)\n");
        lua.append("c95727991={}\n");
        lua.append("c95727991.__index=c95727991\n");
        lua.append("if Card then setmetatable(c95727991,Card) end\n");
        lua.append("function c95727991.initial_effect(c)\n");
        lua.append("\tlocal e1=Effect.CreateEffect(c)\n");
        lua.append("\te1:SetDescription(aux.Stringid(95727991,0))\n");
        lua.append("\te1:SetCategory(CATEGORY_DAMAGE)\n");
        lua.append("\te1:SetProperty(EFFECT_FLAG_PLAYER_TARGET)\n");
        lua.append("\te1:SetType(EFFECT_TYPE_IGNITION)\n");
        lua.append("\te1:SetRange(LOCATION_MZONE)\n");
        lua.append("\te1:SetCost(c95727991.cost)\n");
        lua.append("\te1:SetTarget(c95727991.target)\n");
        lua.append("\te1:SetOperation(c95727991.operation)\n");
        lua.append("\tc:RegisterEffect(e1)\n");
        lua.append("end\n");
        lua.append("function c95727991.filter(c)\n");
        lua.append("\treturn c:GetAttack()>0\n");
        lua.append("end\n");
        lua.append("function c95727991.cost(e,tp,eg,ep,ev,re,r,rp,chk)\n");
        lua.append("\tif chk==0 then return Duel.CheckReleaseGroup(tp,c95727991.filter,1,nil) end\n");
        lua.append("\tlocal sg=Duel.SelectReleaseGroup(tp,c95727991.filter,1,1,nil)\n");
        lua.append("\te:SetLabel(math.floor(sg:GetFirst():GetAttack()/2))\n");
        lua.append("\tDuel.Release(sg,REASON_COST)\n");
        lua.append("end\n");
        lua.append("function c95727991.target(e,tp,eg,ep,ev,re,r,rp,chk)\n");
        lua.append("\tif chk==0 then return true end\n");
        lua.append("\tDuel.SetTargetPlayer(1-tp)\n");
        lua.append("\tDuel.SetTargetParam(e:GetLabel())\n");
        lua.append("\tDuel.SetOperationInfo(0,CATEGORY_DAMAGE,nil,0,1-tp,e:GetLabel())\n");
        lua.append("end\n");
        lua.append("function c95727991.operation(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\tlocal p,d=Duel.GetChainInfo(0,CHAININFO_TARGET_PLAYER,CHAININFO_TARGET_PARAM)\n");
        lua.append("\tDuel.Damage(p,d,REASON_EFFECT)\n");
        lua.append("end\n");
    }

    /**
     * 2000-07-13 Pre-2015 Original Sinister Serpent (キラー・スネーク, 8131171):
     * During your Standby Phase, if this card is in your GY, you can return it to your hand
     * with NO once-per-turn lock and NO End Phase banish cost.
     */
    private static void appendSinisterSerpentPreErrata(StringBuilder lua) {
        lua.append("\n-- Pre-2015 Original Sinister Serpent (8131171)\n");
        lua.append("c8131171={}\n");
        lua.append("c8131171.__index=c8131171\n");
        lua.append("if Card then setmetatable(c8131171,Card) end\n");
        lua.append("function c8131171.initial_effect(c)\n");
        lua.append("\tlocal e1=Effect.CreateEffect(c)\n");
        lua.append("\te1:SetDescription(aux.Stringid(8131171,0))\n");
        lua.append("\te1:SetType(EFFECT_TYPE_TRIGGER_O+EFFECT_TYPE_FIELD)\n");
        lua.append("\te1:SetCategory(CATEGORY_TOHAND)\n");
        lua.append("\te1:SetCode(EVENT_PHASE+PHASE_STANDBY)\n");
        lua.append("\te1:SetRange(LOCATION_GRAVE)\n");
        lua.append("\te1:SetCountLimit(1)\n");
        lua.append("\te1:SetCondition(c8131171.condition)\n");
        lua.append("\te1:SetTarget(c8131171.target)\n");
        lua.append("\te1:SetOperation(c8131171.operation)\n");
        lua.append("\tc:RegisterEffect(e1)\n");
        lua.append("end\n");
        lua.append("function c8131171.condition(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\treturn Duel.GetTurnPlayer()==tp\n");
        lua.append("end\n");
        lua.append("function c8131171.target(e,tp,eg,ep,ev,re,r,rp,chk)\n");
        lua.append("\tif chk==0 then return e:GetHandler():IsAbleToHand() end\n");
        lua.append("\tDuel.SetOperationInfo(0,CATEGORY_TOHAND,e:GetHandler(),1,0,0)\n");
        lua.append("end\n");
        lua.append("function c8131171.operation(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\tif e:GetHandler():IsRelateToEffect(e) then\n");
        lua.append("\t\tDuel.SendtoHand(e:GetHandler(),nil,REASON_EFFECT)\n");
        lua.append("\tend\n");
        lua.append("end\n");
    }

    /**
     * 2000-09-28 Pre-2017 Original Imperial Order (王宮の勅命, 61740673):
     * Negates all Spell effects on the field; during YOUR Standby Phase ONLY, you may pay 700 LP
     * or choose to destroy this card (allowing controller to turn it off before playing own Spells).
     */
    private static void appendImperialOrderPreErrata(StringBuilder lua) {
        lua.append("\n-- Pre-2017 Original Imperial Order (61740673)\n");
        lua.append("c61740673={}\n");
        lua.append("c61740673.__index=c61740673\n");
        lua.append("if Card then setmetatable(c61740673,Card) end\n");
        lua.append("function c61740673.initial_effect(c)\n");
        lua.append("\tlocal e1=Effect.CreateEffect(c)\n");
        lua.append("\te1:SetType(EFFECT_TYPE_ACTIVATE)\n");
        lua.append("\te1:SetCode(EVENT_FREE_CHAIN)\n");
        lua.append("\tc:RegisterEffect(e1)\n");
        lua.append("\tlocal e2=Effect.CreateEffect(c)\n");
        lua.append("\te2:SetType(EFFECT_TYPE_FIELD)\n");
        lua.append("\te2:SetCode(EFFECT_DISABLE)\n");
        lua.append("\te2:SetRange(LOCATION_SZONE)\n");
        lua.append("\te2:SetTargetRange(LOCATION_SZONE,LOCATION_SZONE)\n");
        lua.append("\te2:SetTarget(c61740673.distarget)\n");
        lua.append("\tc:RegisterEffect(e2)\n");
        lua.append("\tlocal e3=Effect.CreateEffect(c)\n");
        lua.append("\te3:SetType(EFFECT_TYPE_FIELD+EFFECT_TYPE_CONTINUOUS)\n");
        lua.append("\te3:SetCode(EVENT_CHAIN_SOLVING)\n");
        lua.append("\te3:SetRange(LOCATION_SZONE)\n");
        lua.append("\te3:SetOperation(c61740673.disoperation)\n");
        lua.append("\tc:RegisterEffect(e3)\n");
        lua.append("\tlocal e4=Effect.CreateEffect(c)\n");
        lua.append("\te4:SetType(EFFECT_TYPE_FIELD+EFFECT_TYPE_CONTINUOUS)\n");
        lua.append("\te4:SetProperty(EFFECT_FLAG_CANNOT_DISABLE+EFFECT_FLAG_UNCOPYABLE)\n");
        lua.append("\te4:SetCode(EVENT_PHASE+PHASE_STANDBY)\n");
        lua.append("\te4:SetRange(LOCATION_SZONE)\n");
        lua.append("\te4:SetCountLimit(1)\n");
        lua.append("\te4:SetCondition(c61740673.mtcon)\n");
        lua.append("\te4:SetOperation(c61740673.mtop)\n");
        lua.append("\tc:RegisterEffect(e4)\n");
        lua.append("end\n");
        lua.append("function c61740673.distarget(e,c)\n");
        lua.append("\treturn c~=e:GetHandler() and c:IsType(TYPE_SPELL)\n");
        lua.append("end\n");
        lua.append("function c61740673.disoperation(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\tlocal tl=Duel.GetChainInfo(ev,CHAININFO_TRIGGERING_LOCATION)\n");
        lua.append("\tif bit.band(tl,LOCATION_SZONE)~=0 and re:IsActiveType(TYPE_SPELL) then\n");
        lua.append("\t\tDuel.NegateEffect(ev)\n");
        lua.append("\tend\n");
        lua.append("end\n");
        lua.append("function c61740673.mtcon(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\treturn Duel.GetTurnPlayer()==tp\n");
        lua.append("end\n");
        lua.append("function c61740673.mtop(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\tif Duel.CheckLPCost(tp,700) and Duel.SelectYesNo(tp,aux.Stringid(61740673,0)) then\n");
        lua.append("\t\tDuel.PayLPCost(tp,700)\n");
        lua.append("\telse\n");
        lua.append("\t\tDuel.Destroy(e:GetHandler(),REASON_COST)\n");
        lua.append("\tend\n");
        lua.append("end\n");
    }

    /**
     * 2000-12-07 Pre-2015 Original Ring of Destruction (破壊輪, 83555666):
     * Activatable on either player's turn (no HOPT), targets ANY face-up monster on either side
     * (no ATK <= LP limit), destroys it, and inflicts its ATK simultaneously to BOTH players.
     */
    private static void appendRingOfDestructionPreErrata(StringBuilder lua) {
        lua.append("\n-- Pre-2015 Original Ring of Destruction (83555666)\n");
        lua.append("c83555666={}\n");
        lua.append("c83555666.__index=c83555666\n");
        lua.append("if Card then setmetatable(c83555666,Card) end\n");
        lua.append("function c83555666.initial_effect(c)\n");
        lua.append("\tlocal e1=Effect.CreateEffect(c)\n");
        lua.append("\te1:SetCategory(CATEGORY_DESTROY+CATEGORY_DAMAGE)\n");
        lua.append("\te1:SetType(EFFECT_TYPE_ACTIVATE)\n");
        lua.append("\te1:SetProperty(EFFECT_FLAG_CARD_TARGET)\n");
        lua.append("\te1:SetCode(EVENT_FREE_CHAIN)\n");
        lua.append("\te1:SetHintTiming(0,TIMINGS_CHECK_MONSTER+TIMING_END_PHASE)\n");
        lua.append("\te1:SetTarget(c83555666.target)\n");
        lua.append("\te1:SetOperation(c83555666.activate)\n");
        lua.append("\tc:RegisterEffect(e1)\n");
        lua.append("end\n");
        lua.append("function c83555666.target(e,tp,eg,ep,ev,re,r,rp,chk,chkc)\n");
        lua.append("\tif chkc then return chkc:IsLocation(LOCATION_MZONE) and chkc:IsFaceup() end\n");
        lua.append("\tif chk==0 then return Duel.IsExistingTarget(Card.IsFaceup,tp,LOCATION_MZONE,LOCATION_MZONE,1,nil) end\n");
        lua.append("\tDuel.Hint(HINT_SELECTMSG,tp,HINTMSG_DESTROY)\n");
        lua.append("\tlocal g=Duel.SelectTarget(tp,Card.IsFaceup,tp,LOCATION_MZONE,LOCATION_MZONE,1,1,nil)\n");
        lua.append("\tDuel.SetOperationInfo(0,CATEGORY_DESTROY,g,1,0,0)\n");
        lua.append("\tDuel.SetOperationInfo(0,CATEGORY_DAMAGE,nil,0,PLAYER_ALL,0)\n");
        lua.append("end\n");
        lua.append("function c83555666.activate(e,tp,eg,ep,ev,re,r,rp)\n");
        lua.append("\tlocal tc=Duel.GetFirstTarget()\n");
        lua.append("\tif tc:IsRelateToEffect(e) and tc:IsFaceup() and Duel.Destroy(tc,REASON_EFFECT)~=0 then\n");
        lua.append("\t\tlocal atk=tc:GetAttack()\n");
        lua.append("\t\tif atk<0 then atk=0 end\n");
        lua.append("\t\tDuel.Damage(tp,atk,REASON_EFFECT,true)\n");
        lua.append("\t\tDuel.Damage(1-tp,atk,REASON_EFFECT,true)\n");
        lua.append("\t\tDuel.RDComplete()\n");
        lua.append("\tend\n");
        lua.append("end\n");
    }

    /**
     * Pre-errata OCG Last Will (遺言状, 85602018):
     * <ul>
     *   <li>{@code unlimitedAnyMonster == true} (1999-12-16 EX original until 2000-03-15):
     *       Whenever ANY monster (yours or opponent's, from field/hand/deck) is sent to the GY
     *       during that turn, you may Special Summon 1 monster with ATK &lt;= 1500 from your Deck
     *       for each monster sent (NO once-per-turn cap — authentic Cannon Soldier + Last Will loop!).</li>
     *   <li>{@code unlimitedAnyMonster == false} (2000-03-16 Jump #16 ruling until 2000-04-19):
     *       Own monster sent to GY from any location (hand/field/deck), once per copy per turn.</li>
     * </ul>
     */
    private static void appendLastWillPreErrata(StringBuilder lua, boolean unlimitedAnyMonster) {
        if (unlimitedAnyMonster) {
            lua.append("\n-- 1999-12-16 EX Original Last Will (85602018): unlimited triggers per turn, any monster from any location\n");
            lua.append("c85602018={}\n");
            lua.append("c85602018.__index=c85602018\n");
            lua.append("if Card then setmetatable(c85602018,Card) end\n");
            lua.append("c85602018.turn_id=-1\n");
            lua.append("function c85602018.ensure_turn()\n");
            lua.append("\tlocal t=Duel.GetTurnCount()\n");
            lua.append("\tif c85602018.turn_id~=t then\n");
            lua.append("\t\tc85602018.turn_id=t\n");
            lua.append("\t\tc85602018.sent_total=0\n");
            lua.append("\t\tc85602018.active_copies={[0]=0,[1]=0}\n");
            lua.append("\t\tc85602018.credits={[0]=0,[1]=0}\n");
            lua.append("\t\tc85602018.listener_reg={[0]=false,[1]=false}\n");
            lua.append("\tend\n");
            lua.append("end\n");
            lua.append("function c85602018.initial_effect(c)\n");
            lua.append("\tlocal e1=Effect.CreateEffect(c)\n");
            lua.append("\te1:SetType(EFFECT_TYPE_ACTIVATE)\n");
            lua.append("\te1:SetCode(EVENT_FREE_CHAIN)\n");
            lua.append("\te1:SetTarget(c85602018.target)\n");
            lua.append("\te1:SetOperation(c85602018.activate)\n");
            lua.append("\tc:RegisterEffect(e1)\n");
            lua.append("\tif not c85602018.global_check then\n");
            lua.append("\t\tc85602018.global_check=true\n");
            lua.append("\t\tlocal ge1=Effect.CreateEffect(c)\n");
            lua.append("\t\tge1:SetType(EFFECT_TYPE_FIELD+EFFECT_TYPE_CONTINUOUS)\n");
            lua.append("\t\tge1:SetCode(EVENT_TO_GRAVE)\n");
            lua.append("\t\tge1:SetOperation(c85602018.checkop)\n");
            lua.append("\t\tDuel.RegisterEffect(ge1,0)\n");
            lua.append("\tend\n");
            lua.append("end\n");
            lua.append("function c85602018.checkop(e,tp,eg,ep,ev,re,r,rp)\n");
            lua.append("\tc85602018.ensure_turn()\n");
            lua.append("\tlocal ct=eg:FilterCount(Card.IsType,nil,TYPE_MONSTER)\n");
            lua.append("\tif ct>0 then\n");
            lua.append("\t\tc85602018.sent_total=c85602018.sent_total+ct\n");
            lua.append("\t\tfor p=0,1 do\n");
            lua.append("\t\t\tlocal copies=c85602018.active_copies[p] or 0\n");
            lua.append("\t\t\tif copies>0 then\n");
            lua.append("\t\t\t\tc85602018.credits[p]=(c85602018.credits[p] or 0)+ct*copies\n");
            lua.append("\t\t\tend\n");
            lua.append("\t\tend\n");
            lua.append("\tend\n");
            lua.append("end\n");
            lua.append("function c85602018.spfilter(c,e,tp)\n");
            lua.append("\treturn c:IsAttackBelow(1500) and c:IsCanBeSpecialSummoned(e,0,tp,false,false)\n");
            lua.append("end\n");
            lua.append("function c85602018.target(e,tp,eg,ep,ev,re,r,rp,chk)\n");
            lua.append("\tif chk==0 then return true end\n");
            lua.append("\tc85602018.ensure_turn()\n");
            lua.append("\tif c85602018.sent_total>0 then\n");
            lua.append("\t\te:SetCategory(CATEGORY_SPECIAL_SUMMON)\n");
            lua.append("\t\tDuel.SetOperationInfo(0,CATEGORY_SPECIAL_SUMMON,nil,1,tp,LOCATION_DECK)\n");
            lua.append("\telse\n");
            lua.append("\t\te:SetCategory(0)\n");
            lua.append("\tend\n");
            lua.append("end\n");
            lua.append("function c85602018.consume_credits(e,tp,show_hint)\n");
            lua.append("\tc85602018.ensure_turn()\n");
            lua.append("\twhile (c85602018.credits[tp] or 0)>0\n");
            lua.append("\t\tand Duel.GetLocationCount(tp,LOCATION_MZONE)>0\n");
            lua.append("\t\tand Duel.IsExistingMatchingCard(c85602018.spfilter,tp,LOCATION_DECK,0,1,nil,e,tp) do\n");
            lua.append("\t\tif Duel.SelectYesNo(tp,aux.Stringid(85602018,0)) then\n");
            lua.append("\t\t\tc85602018.credits[tp]=c85602018.credits[tp]-1\n");
            lua.append("\t\t\tif show_hint then Duel.Hint(HINT_CARD,0,85602018) end\n");
            lua.append("\t\t\tDuel.Hint(HINT_SELECTMSG,tp,HINTMSG_SPSUMMON)\n");
            lua.append("\t\t\tlocal g=Duel.SelectMatchingCard(tp,c85602018.spfilter,tp,LOCATION_DECK,0,1,1,nil,e,tp)\n");
            lua.append("\t\t\tif g:GetCount()>0 then\n");
            lua.append("\t\t\t\tDuel.SpecialSummon(g,0,tp,tp,false,false,POS_FACEUP)\n");
            lua.append("\t\t\telse\n");
            lua.append("\t\t\t\tc85602018.credits[tp]=0\n");
            lua.append("\t\t\t\tbreak\n");
            lua.append("\t\t\tend\n");
            lua.append("\t\telse\n");
            lua.append("\t\t\tc85602018.credits[tp]=0\n");
            lua.append("\t\t\tbreak\n");
            lua.append("\t\tend\n");
            lua.append("\tend\n");
            lua.append("end\n");
            lua.append("function c85602018.activate(e,tp,eg,ep,ev,re,r,rp)\n");
            lua.append("\tc85602018.ensure_turn()\n");
            lua.append("\tc85602018.active_copies[tp]=(c85602018.active_copies[tp] or 0)+1\n");
            lua.append("\tif c85602018.sent_total>0 then\n");
            lua.append("\t\tc85602018.credits[tp]=(c85602018.credits[tp] or 0)+c85602018.sent_total\n");
            lua.append("\t\tc85602018.consume_credits(e,tp,false)\n");
            lua.append("\tend\n");
            lua.append("\tif not c85602018.listener_reg[tp] then\n");
            lua.append("\t\tc85602018.listener_reg[tp]=true\n");
            lua.append("\t\tlocal e2=Effect.CreateEffect(e:GetHandler())\n");
            lua.append("\t\te2:SetType(EFFECT_TYPE_FIELD+EFFECT_TYPE_CONTINUOUS)\n");
            lua.append("\t\te2:SetCode(EVENT_FREE_CHAIN)\n");
            lua.append("\t\te2:SetCondition(c85602018.spcon)\n");
            lua.append("\t\te2:SetOperation(c85602018.spop)\n");
            lua.append("\t\te2:SetReset(RESET_PHASE+PHASE_END)\n");
            lua.append("\t\tDuel.RegisterEffect(e2,tp)\n");
            lua.append("\t\tlocal e3=e2:Clone()\n");
            lua.append("\t\te3:SetCode(EVENT_CHAIN_END)\n");
            lua.append("\t\tDuel.RegisterEffect(e3,tp)\n");
            lua.append("\tend\n");
            lua.append("end\n");
            lua.append("function c85602018.spcon(e,tp,eg,ep,ev,re,r,rp)\n");
            lua.append("\tc85602018.ensure_turn()\n");
            lua.append("\treturn (c85602018.credits[tp] or 0)>0\n");
            lua.append("\t\tand Duel.GetLocationCount(tp,LOCATION_MZONE)>0\n");
            lua.append("\t\tand Duel.IsExistingMatchingCard(c85602018.spfilter,tp,LOCATION_DECK,0,1,nil,e,tp)\n");
            lua.append("end\n");
            lua.append("function c85602018.spop(e,tp,eg,ep,ev,re,r,rp)\n");
            lua.append("\tc85602018.consume_credits(e,tp,true)\n");
            lua.append("end\n");
        } else {
            lua.append("\n-- 2000-03-16 Jump #16 Ruling Last Will (85602018): own monster from any location to GY, once per copy\n");
            lua.append("c85602018={}\n");
            lua.append("c85602018.__index=c85602018\n");
            lua.append("if Card then setmetatable(c85602018,Card) end\n");
            lua.append("c85602018.turn_id=-1\n");
            lua.append("c85602018.sent_count={[0]=0,[1]=0}\n");
            lua.append("function c85602018.ensure_turn()\n");
            lua.append("\tlocal tc=Duel.GetTurnCount()\n");
            lua.append("\tif c85602018.turn_id~=tc then\n");
            lua.append("\t\tc85602018.turn_id=tc\n");
            lua.append("\t\tc85602018.sent_count={[0]=0,[1]=0}\n");
            lua.append("\tend\n");
            lua.append("end\n");
            lua.append("function c85602018.initial_effect(c)\n");
            lua.append("\tlocal e1=Effect.CreateEffect(c)\n");
            lua.append("\te1:SetType(EFFECT_TYPE_ACTIVATE)\n");
            lua.append("\te1:SetCode(EVENT_FREE_CHAIN)\n");
            lua.append("\te1:SetTarget(c85602018.target)\n");
            lua.append("\te1:SetOperation(c85602018.activate)\n");
            lua.append("\tc:RegisterEffect(e1)\n");
            lua.append("\tif not c85602018.global_check then\n");
            lua.append("\t\tc85602018.global_check=true\n");
            lua.append("\t\tlocal ge1=Effect.CreateEffect(c)\n");
            lua.append("\t\tge1:SetType(EFFECT_TYPE_FIELD+EFFECT_TYPE_CONTINUOUS)\n");
            lua.append("\t\tge1:SetCode(EVENT_TO_GRAVE)\n");
            lua.append("\t\tge1:SetOperation(c85602018.checkop)\n");
            lua.append("\t\tDuel.RegisterEffect(ge1,0)\n");
            lua.append("\tend\n");
            lua.append("end\n");
            lua.append("function c85602018.cfilter(c,tp)\n");
            lua.append("\treturn c:IsControler(tp) and c:IsType(TYPE_MONSTER)\n");
            lua.append("end\n");
            lua.append("function c85602018.checkop(e,tp,eg,ep,ev,re,r,rp)\n");
            lua.append("\tc85602018.ensure_turn()\n");
            lua.append("\tfor p=0,1 do\n");
            lua.append("\t\tif eg:IsExists(c85602018.cfilter,1,nil,p) then\n");
            lua.append("\t\t\tc85602018.sent_count[p]=(c85602018.sent_count[p] or 0)+1\n");
            lua.append("\t\t\tDuel.RegisterFlagEffect(p,85602018,RESET_PHASE+PHASE_END,0,1)\n");
            lua.append("\t\tend\n");
            lua.append("\tend\n");
            lua.append("end\n");
            lua.append("function c85602018.spfilter(c,e,tp)\n");
            lua.append("\treturn c:IsAttackBelow(1500) and c:IsCanBeSpecialSummoned(e,0,tp,false,false)\n");
            lua.append("end\n");
            lua.append("function c85602018.target(e,tp,eg,ep,ev,re,r,rp,chk)\n");
            lua.append("\tif chk==0 then return true end\n");
            lua.append("\tc85602018.ensure_turn()\n");
            lua.append("\tif Duel.GetFlagEffect(tp,85602018)~=0 then\n");
            lua.append("\t\te:SetCategory(CATEGORY_SPECIAL_SUMMON)\n");
            lua.append("\t\tDuel.SetOperationInfo(0,CATEGORY_SPECIAL_SUMMON,nil,1,tp,LOCATION_DECK)\n");
            lua.append("\t\te:SetLabel(1)\n");
            lua.append("\telse\n");
            lua.append("\t\te:SetCategory(0)\n");
            lua.append("\t\te:SetLabel(0)\n");
            lua.append("\tend\n");
            lua.append("end\n");
            lua.append("function c85602018.activate(e,tp,eg,ep,ev,re,r,rp)\n");
            lua.append("\tc85602018.ensure_turn()\n");
            lua.append("\tif e:GetLabel()==1\n");
            lua.append("\t\tand Duel.GetLocationCount(tp,LOCATION_MZONE)>0\n");
            lua.append("\t\tand Duel.IsExistingMatchingCard(c85602018.spfilter,tp,LOCATION_DECK,0,1,nil,e,tp)\n");
            lua.append("\t\tand Duel.SelectYesNo(tp,aux.Stringid(85602018,0)) then\n");
            lua.append("\t\tDuel.Hint(HINT_SELECTMSG,tp,HINTMSG_SPSUMMON)\n");
            lua.append("\t\tlocal g=Duel.SelectMatchingCard(tp,c85602018.spfilter,tp,LOCATION_DECK,0,1,1,nil,e,tp)\n");
            lua.append("\t\tif g:GetCount()>0 then\n");
            lua.append("\t\t\tDuel.SpecialSummon(g,0,tp,tp,false,false,POS_FACEUP)\n");
            lua.append("\t\tend\n");
            lua.append("\telse\n");
            lua.append("\t\tlocal box={used=false,last_seen=(c85602018.sent_count[tp] or 0)}\n");
            lua.append("\t\tlocal e1=Effect.CreateEffect(e:GetHandler())\n");
            lua.append("\t\tlocal e2=Effect.CreateEffect(e:GetHandler())\n");
            lua.append("\t\tlocal function spcon(ev_e,ev_tp)\n");
            lua.append("\t\t\tc85602018.ensure_turn()\n");
            lua.append("\t\t\treturn not box.used\n");
            lua.append("\t\t\t\tand (c85602018.sent_count[ev_tp] or 0)>box.last_seen\n");
            lua.append("\t\t\t\tand Duel.GetLocationCount(ev_tp,LOCATION_MZONE)>0\n");
            lua.append("\t\t\t\tand Duel.IsExistingMatchingCard(c85602018.spfilter,ev_tp,LOCATION_DECK,0,1,nil,ev_e,ev_tp)\n");
            lua.append("\t\tend\n");
            lua.append("\t\tlocal function spop(ev_e,ev_tp)\n");
            lua.append("\t\t\tc85602018.ensure_turn()\n");
            lua.append("\t\t\tbox.last_seen=c85602018.sent_count[ev_tp] or 0\n");
            lua.append("\t\t\tif Duel.SelectYesNo(ev_tp,aux.Stringid(85602018,0)) then\n");
            lua.append("\t\t\t\tbox.used=true\n");
            lua.append("\t\t\t\te1:Reset()\n");
            lua.append("\t\t\t\te2:Reset()\n");
            lua.append("\t\t\t\tDuel.Hint(HINT_CARD,0,85602018)\n");
            lua.append("\t\t\t\tDuel.Hint(HINT_SELECTMSG,ev_tp,HINTMSG_SPSUMMON)\n");
            lua.append("\t\t\t\tlocal g=Duel.SelectMatchingCard(ev_tp,c85602018.spfilter,ev_tp,LOCATION_DECK,0,1,1,nil,ev_e,ev_tp)\n");
            lua.append("\t\t\t\tif g:GetCount()>0 then\n");
            lua.append("\t\t\t\t\tDuel.SpecialSummon(g,0,ev_tp,ev_tp,false,false,POS_FACEUP)\n");
            lua.append("\t\t\t\tend\n");
            lua.append("\t\t\tend\n");
            lua.append("\t\tend\n");
            lua.append("\t\te1:SetType(EFFECT_TYPE_FIELD+EFFECT_TYPE_CONTINUOUS)\n");
            lua.append("\t\te1:SetCode(EVENT_FREE_CHAIN)\n");
            lua.append("\t\te1:SetCondition(spcon)\n");
            lua.append("\t\te1:SetOperation(spop)\n");
            lua.append("\t\te1:SetReset(RESET_PHASE+PHASE_END)\n");
            lua.append("\t\tDuel.RegisterEffect(e1,tp)\n");
            lua.append("\t\te2:SetType(EFFECT_TYPE_FIELD+EFFECT_TYPE_CONTINUOUS)\n");
            lua.append("\t\te2:SetCode(EVENT_CHAIN_END)\n");
            lua.append("\t\te2:SetCondition(spcon)\n");
            lua.append("\t\te2:SetOperation(spop)\n");
            lua.append("\t\te2:SetReset(RESET_PHASE+PHASE_END)\n");
            lua.append("\t\tDuel.RegisterEffect(e2,tp)\n");
            lua.append("\tend\n");
            lua.append("end\n");
        }
    }
}
