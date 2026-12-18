from dataclasses import replace
from unittest import TestCase

from engine import Case, Item, Voucher
from time_budget import Payment, peak_cash, revised, valid_payments


class TestTiming(TestCase):
    def setUp(self):
        self.items=(Item("early",10000,10000,(0.,1.,0.,0.),wait_days=3,exclusive="pool"),
                    Item("late",0,0,(0.,1.,0.,0.),wait_days=12,exclusive="pool",alternative=True))
        self.payments={"early":(Payment(0,10000),Payment(25,-10000)),"late":()}
        self.case=Case("case",35,"청주시",(Voucher("activity",1727000),),6000,5940,17270,
                       (0.,1.,0.,0.),(0.,1.,0.,0.),100,self.items)
        self.due=(None,7,None,None)
        self.milestones={"early":3,"late":12}

    def test_early_when_time_matters(self):
        result=revised(self.case,self.due,self.payments,10000,milestone_days=self.milestones)
        self.assertEqual(result["plan"]["items"][0]["id"],"early")
        self.assertEqual(result["plan"]["care_lost_minutes"],35)

    def test_free_when_time_does_not_matter(self):
        result=revised(self.case,(None,)*4,self.payments,0)
        self.assertEqual(result["plan"]["items"][0]["id"],"late")

    def test_essential_needs_cash_and_time(self):
        essential=replace(self.case,essential=(0.,1.,0.,0.))
        self.assertEqual(revised(essential,self.due,self.payments,9999,milestone_days=self.milestones)["status"],
                         "no_confirmed_timed_plan")

    def test_first_start_is_not_completion(self):
        essential=replace(self.case,essential=(0.,1.,0.,0.))
        timing={"early":8,"late":12}
        self.assertIsNone(revised(essential,self.due,self.payments,10000,milestone_days=timing)["plan"])
        self.assertIsNone(revised(essential,self.due,self.payments,10000)["plan"])

    def test_unknown_schedule_not_finance_confirmation(self):
        essential=replace(self.case,essential=(0.,1.,0.,0.))
        self.assertIsNone(revised(essential,self.due,{"late":()},10000,milestone_days=self.milestones)["plan"])

    def test_cash_peak_depends_on_event_order(self):
        self.assertEqual(peak_cash((Payment(0,8000),Payment(5,10000),Payment(5,-8000),Payment(7,-10000))),18000)
        self.assertEqual(peak_cash((Payment(0,8000),Payment(4,-8000),Payment(5,10000),Payment(7,-10000))),10000)

    def test_no_refund_before_payment_or_above_budget(self):
        with self.assertRaises(ValueError):
            peak_cash((Payment(2,-1000),Payment(3,1000)))
        with self.assertRaises(ValueError):
            valid_payments(self.items[0],(Payment(0,11000),Payment(9,-11000)))
